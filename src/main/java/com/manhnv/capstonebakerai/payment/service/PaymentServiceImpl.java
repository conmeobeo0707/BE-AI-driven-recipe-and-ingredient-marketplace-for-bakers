package com.manhnv.capstonebakerai.payment.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.entity.OrderItem;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.enums.PaymentMethod;
import com.manhnv.capstonebakerai.order.exception.OrderErrorCode;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import com.manhnv.capstonebakerai.payment.dto.response.PayosLinkResponse;
import com.manhnv.capstonebakerai.payment.entity.Payment;
import com.manhnv.capstonebakerai.payment.enums.*;
import com.manhnv.capstonebakerai.payment.event.PaymentPaidEvent;
import com.manhnv.capstonebakerai.payment.exception.PaymentErrorCode;
import com.manhnv.capstonebakerai.payment.repository.PaymentRepository;
import com.manhnv.capstonebakerai.receipt.enums.ReceiptCategoryType;
import com.manhnv.capstonebakerai.receipt.service.ReceiptVoucherService;
import com.manhnv.capstonebakerai.warehouse.service.InventoryService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.payos.PayOS;
import vn.payos.exception.PayOSException;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.v2.paymentRequests.PaymentLink;
import vn.payos.model.webhooks.Webhook;
import vn.payos.model.webhooks.WebhookData;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class PaymentServiceImpl implements PaymentService {

    PaymentRepository paymentRepository;
    OrderRepository orderRepository;
    CustomerRepository customerRepository;
    ReceiptVoucherService receiptVoucherService;
    InventoryService inventoryService;
    ApplicationEventPublisher eventPublisher;
    PayOS payOS;

    @NonFinal @Value("${payos.return-url}") String returnUrl;
    @NonFinal @Value("${payos.cancel-url}") String cancelUrl;

    private static final String PAYOS_SUCCESS_CODE = "00";

    @Override
    @Transactional
    public void createPending(UUID orderId, PaymentMethod method, BigDecimal amount) {
        paymentRepository.save(Payment.builder()
                        .type(PaymentType.SALE)
                        .direction(PaymentDirection.IN)
                        .orderId(orderId)
                        .method(method)
                        .amount(amount)
                        .status(PaymentStatus.PENDING)
                .build());
    }

    @Override
    @Transactional
    public PayosLinkResponse createPayosLink(UUID userId, UUID orderId) {
        Customer customer = customerRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(OrderErrorCode.CUSTOMER_NOT_FOUND));
        Order order = orderRepository.findByIdForUpdate(orderId)
                .filter(o -> o.getCustomer().getId().equals(customer.getId()))
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        Payment payment = paymentRepository.findByOrderIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(PaymentErrorCode.PAYMENT_NOT_FOUND));

        if (payment.getMethod() != PaymentMethod.PAYOS) throw new AppException(PaymentErrorCode.PAYMENT_NOT_PAYOS);
        if (payment.getStatus() != PaymentStatus.PENDING) throw new AppException(PaymentErrorCode.PAYMENT_NOT_PENDING);
        if (order.getStatus() != OrderStatus.AWAITING_PAYMENT) {
            PaymentErrorCode code = PaymentErrorCode.ORDER_NOT_AWAITING_PAYMENT;
            throw new AppException(code, code.getMessage(), Map.of("currentStatus", order.getStatus()));
        }

        if (payment.getCheckoutUrl() != null) {
            PaymentLink link;
            try {
                link = payOS.paymentRequests().get(Long.parseLong(payment.getExternalId()));
            } catch (PayOSException e) {
                // không biết link cũ ra sao thì không tạo link mới, tránh khách trả tiền hai lần
                log.warn("PayOS get link failed, payment={}", payment.getId(), e);
                throw new AppException(PaymentErrorCode.PAYOS_CREATE_LINK_FAILED);
            }

            switch (link.getStatus()) {
                case PENDING, PROCESSING -> {
                    return new PayosLinkResponse(payment.getId(), payment.getCheckoutUrl());
                }
                case PAID -> {
                    markPaid(payment, ReceiptCategoryType.SALE,
                            null, "Thanh toán PayOS (đồng bộ), orderCode=" + payment.getExternalId());
                    eventPublisher.publishEvent(new PaymentPaidEvent(payment.getOrderId()));
                    return new PayosLinkResponse(payment.getId(), null);   // null = đã thanh toán rồi
                }
                default -> {   // CANCELLED, EXPIRED
                    payment.setExternalId(null);
                    payment.setCheckoutUrl(null);
                    // rơi xuống dưới để tạo link mới
                }
            }
        }

        LocalDateTime expiresAt = inventoryService.prepareOrderReservation(orderId, order.getItems().stream()
                .map(OrderItem::toStockLine)
                .toList());
        long orderCode = System.currentTimeMillis() * 1000 + ThreadLocalRandom.current().nextInt(1000);
        try {
            CreatePaymentLinkResponse res = payOS.paymentRequests().create(
                    CreatePaymentLinkRequest.builder()
                            .orderCode(orderCode)
                            .amount(payment.getAmount().longValue())
                            .description("Thanh toán " + order.getCode())   // PayOS giới hạn ~25 ký tự
                            .returnUrl(returnUrl)
                            .cancelUrl(cancelUrl)
                            .expiredAt(expiresAt.atZone(ZoneId.systemDefault()).toEpochSecond())
                            .build());
            payment.setExternalId(String.valueOf(orderCode));
            payment.setCheckoutUrl(res.getCheckoutUrl());
            paymentRepository.save(payment);
            return new PayosLinkResponse(payment.getId(), res.getCheckoutUrl());
        } catch (PayOSException e) {
            log.error("PayOS create link failed, order={}", order.getCode(), e);
            throw new AppException(PaymentErrorCode.PAYOS_CREATE_LINK_FAILED);
        }
    }

    @Override
    @Transactional
    public boolean handlePayosWebhook(Webhook webhook) {
        WebhookData data;
        try {
            data = payOS.webhooks().verify(webhook);
        } catch (Exception e) {
            log.warn("Invalid PayOS webhook signature: {}", e.getMessage());
            return true;   // đã xử lý (bỏ qua)
        }

        Payment payment = paymentRepository
                .findByExternalIdForUpdate(String.valueOf(data.getOrderCode())).orElse(null);
        if (payment == null) return false;

        if (payment.getStatus() != PaymentStatus.PENDING) {
            log.info("Payment [{}] already {}, skip", payment.getId(), payment.getStatus());
            if (payment.getStatus() == PaymentStatus.PAID && PAYOS_SUCCESS_CODE.equals(data.getCode())
                    && payment.getAmount().longValue() == data.getAmount()) {
                eventPublisher.publishEvent(new PaymentPaidEvent(payment.getOrderId()));
            }
            return true;
        }
        if (!PAYOS_SUCCESS_CODE.equals(data.getCode())) {
            payment.setStatus(PaymentStatus.FAILED);
            paymentRepository.save(payment);
            inventoryService.releaseOrderReservation(payment.getOrderId());
            return true;
        }
        if (payment.getAmount().longValue() != data.getAmount()) {
            log.error("Payment [{}] amount mismatch: expected {}, got {}",
                    payment.getId(), payment.getAmount(), data.getAmount());
            return true;                                   // không đánh dấu PAID, cần đối soát tay
        }

        markPaid(payment, ReceiptCategoryType.SALE,
                data.getReference(), "Thanh toán PayOS, orderCode=" + data.getOrderCode());
        eventPublisher.publishEvent(new PaymentPaidEvent(payment.getOrderId()));
        return true;
    }

    @Override
    @Transactional
    public void settleCod(Order order) {
        Payment payment = paymentRepository.findByOrderId(order.getId())
                .orElseGet(() -> paymentRepository.save(Payment.builder()
                                .type(PaymentType.SALE)
                                .direction(PaymentDirection.IN)
                        .orderId(order.getId()).method(PaymentMethod.COD)
                        .amount(order.getTotal()).status(PaymentStatus.PENDING).build()));
        if (payment.getStatus() == PaymentStatus.PAID) return;   // webhook Goship bắn lặp
        markPaid(payment, ReceiptCategoryType.SETTLEMENT,
                null, "Goship thu hộ đơn COD " + order.getCode());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isPaid(UUID orderId) {
        return paymentRepository.findByOrderId(orderId)
                .map(p -> p.getStatus() == PaymentStatus.PAID).orElse(false);
    }

    @Override
    @Transactional
    public void onOrderCancelled(Order order) {
        paymentRepository.findByOrderIdForUpdate(order.getId()).ifPresent(p -> {
            if (p.getStatus() == PaymentStatus.PENDING) {
                if (!closePayosLink(p)) {
                    // Không đóng được link: KHÔNG đánh FAILED, để webhook còn ghi nhận nếu khách trả tiền
                    log.warn("Order {} cancelled but PayOS link of payment {} could not be closed, check manually",
                            order.getCode(), p.getId());
                    return;
                }
                p.setStatus(PaymentStatus.FAILED);
                paymentRepository.save(p);
            } else if (p.getStatus() == PaymentStatus.PAID) {
                // TODO: hoàn tiền thủ công cho khách (đơn PayOS đã thanh toán)
                log.warn("Order {} cancelled but payment PAID, needs refund", order.getCode());
            }
        });
    }

    /** true = không còn link nào có thể nhận tiền (đã hủy, hết hạn hoặc chưa từng tạo). */
    private boolean closePayosLink(Payment payment) {
        if (payment.getMethod() != PaymentMethod.PAYOS || payment.getExternalId() == null) {
            return true;
        }
        long orderCode = Long.parseLong(payment.getExternalId());
        try {
            payOS.paymentRequests().cancel(orderCode, "Đơn hàng đã bị hủy");
            return true;
        } catch (PayOSException e) {
            log.warn("PayOS cancel link failed, payment={}: {}", payment.getId(), e.getMessage());
            return isLinkAlreadyDead(orderCode);   // cancel lỗi vì link đã hủy/hết hạn thì vẫn coi là ổn
        }
    }

    private boolean isLinkAlreadyDead(long orderCode) {
        try {
            PaymentLink link = payOS.paymentRequests().get(orderCode);
            return switch (link.getStatus()) {
                case CANCELLED, EXPIRED -> true;
                default -> false;   // PAID, PENDING, PROCESSING: không chắc, coi như chưa đóng được
            };
        } catch (PayOSException e) {
            return false;
        }
    }

    private void markPaid(Payment payment, ReceiptCategoryType receiptType, String bankReference, String note) {
        payment.setStatus(PaymentStatus.PAID);
        payment.setPaidAt(LocalDateTime.now());
        payment.setBankReference(bankReference);
        payment.setNote(note);
        paymentRepository.save(payment);

        receiptVoucherService.createFromPayment(payment.getId(), payment.getAmount(), receiptType, note);
    }
}
