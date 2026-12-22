package com.manhnv.capstonebakerai.support.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.expense.enums.ExpenseCategoryType;
import com.manhnv.capstonebakerai.expense.service.ExpenseVoucherService;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.entity.OrderItem;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import com.manhnv.capstonebakerai.order.exception.OrderErrorCode;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import com.manhnv.capstonebakerai.order.service.OrderService;
import com.manhnv.capstonebakerai.payment.service.PaymentService;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.support.dto.request.*;
import com.manhnv.capstonebakerai.support.dto.response.SupportRequestResponse;
import com.manhnv.capstonebakerai.support.entity.ComplaintItem;
import com.manhnv.capstonebakerai.support.entity.SupportRequest;
import com.manhnv.capstonebakerai.support.enums.RequestReason;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.enums.RequestType;
import com.manhnv.capstonebakerai.support.event.SupportRequestCreatedEvent;
import com.manhnv.capstonebakerai.support.event.SupportRequestResolvedEvent;
import com.manhnv.capstonebakerai.support.exception.SupportErrorCode;
import com.manhnv.capstonebakerai.support.mapper.SupportRequestMapper;
import com.manhnv.capstonebakerai.support.repository.SupportRequestRepository;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class SupportRequestServiceImpl implements SupportRequestService{

    SupportRequestRepository requestRepository;
    OrderRepository orderRepository;
    CustomerRepository customerRepository;
    PaymentService paymentService;
    ExpenseVoucherService expenseVoucherService;
    UserSummaryService userSummaryService;
    SupportRequestMapper mapper;
    OrderService orderService;
    SupportFileService supportFileService;
    ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(readOnly = true)
    public boolean canRequestRefund(UUID userId, UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        requireOwner(order, userId);
        return isRefundable(order);
    }

    @Override
    @Transactional
    public SupportRequestResponse createRefund(UUID userId, UUID orderId, RefundRequest request) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        Customer customer = requireOwner(order, userId);
        OrderStatus status = order.getStatus();
        if (status != OrderStatus.CANCELLED && status != OrderStatus.RETURNED) {
            SupportErrorCode code = SupportErrorCode.REFUND_ORDER_STATUS_INVALID;
            Map<String, Object> data = new HashMap<>();
            data.put("currentStatus", status);
            throw new AppException(code, code.getMessage(), data);
        }
        if (!paymentService.isPaid(order.getId())) {
            throw new AppException(SupportErrorCode.REFUND_ORDER_NOT_PAID);
        }
        if (requestRepository.existsByOrderIdAndTypeAndStatusNot(
                order.getId(), RequestType.REFUND, RequestStatus.REJECTED)) {
            throw new AppException(SupportErrorCode.REFUND_ALREADY_REQUESTED);
        }

        SupportRequest entity = SupportRequest.builder()
                .orderId(orderId)
                .customerId(customer.getId())
                .type(RequestType.REFUND)
                .reason(order.getStatus() == OrderStatus.CANCELLED
                        ? RequestReason.CANCELLED_PAID : RequestReason.DELIVERY_RETURNED)
                .status(RequestStatus.PENDING)
                .bankName(request.bankName())
                .accountNumber(request.accountNumber())
                .accountHolder(request.accountHolder())
                .refundAmount(order.getTotal())
                .build();

        var saved = requestRepository.save(entity);
        eventPublisher.publishEvent(new SupportRequestCreatedEvent(saved.getId(), order.getCode()));
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportRequestResponse> getMyRequests(UUID userId, UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        requireOwner(order, userId);
        return requestRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(mapper::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SupportRequestResponse> getAll(RequestStatus status, Pageable pageable) {
        Page<SupportRequest> page = status == null
                ? requestRepository.findAll(pageable)
                : requestRepository.findByStatus(status, pageable);
        return page.map(this::enrich);
    }

    @Override
    @Transactional
    public SupportRequestResponse claim(UUID managerId, UUID id) {
        SupportRequest entity = findForUpdate(id);
        if (entity.getStatus() != RequestStatus.PENDING) {
            throw requestStatusError(SupportErrorCode.SUPPORT_REQUEST_NOT_PENDING, entity.getStatus());
        }
        entity.setStatus(RequestStatus.IN_PROGRESS);
        entity.setClaimedBy(managerId);
        entity.setClaimedAt(LocalDateTime.now());
        return enrich(requestRepository.save(entity));
    }

    @Override
    @Transactional
    public SupportRequestResponse complete(UUID managerId, UUID id, CompleteRefundRequest request) {
        SupportRequest entity = findClaimed(managerId, id);
        require(entity.getType() == RequestType.REFUND);
        supportFileService.requireOwned(managerId, "proofs", request.proofImageUrl());
        entity.setProofImageUrl(request.proofImageUrl());
        entity.setStatus(RequestStatus.COMPLETED);
        publishResolved(entity);
        entity.setResolvedAt(LocalDateTime.now());
        expenseVoucherService.createByType(managerId, ExpenseCategoryType.REFUND, entity.getRefundAmount(),
                "Hoàn tiền cho yêu cầu " + entity.getId());
        return enrich(requestRepository.save(entity));
    }

    @Override
    @Transactional
    public SupportRequestResponse reject(UUID managerId, UUID id, RejectSupportRequest request) {
        SupportRequest entity = findClaimed(managerId, id);
        entity.setRejectReason(request.reason());
        entity.setStatus(RequestStatus.REJECTED);
        publishResolved(entity);
        entity.setResolvedAt(LocalDateTime.now());
        return enrich(requestRepository.save(entity));
    }

    @Override
    @Transactional
    public SupportRequestResponse createComplaint(UUID userId, UUID orderId, ComplaintRequest req) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        Customer customer = requireOwner(order, userId);
        List<ComplaintItem> items = new ArrayList<>();

        if (req.reason() == RequestReason.MISSING_ITEM) {
            if (order.getStatus() != OrderStatus.DELIVERED) {
                throw invalidComplaintStatus(order.getStatus());
            }
            if (order.isReplacement()) {
                throw new AppException(SupportErrorCode.COMPLAINT_REPLACEMENT_NOT_ALLOWED);
            }
            if (req.items() == null || req.items().isEmpty()) {
                throw new AppException(SupportErrorCode.COMPLAINT_ITEMS_REQUIRED);
            }
            if (req.evidenceUrls() == null || req.evidenceUrls().isEmpty()) {
                throw new AppException(SupportErrorCode.COMPLAINT_EVIDENCE_REQUIRED);
            }
            if (requestRepository.existsByOrderIdAndReasonAndStatusNot(
                    orderId, req.reason(), RequestStatus.REJECTED)) {
                throw new AppException(SupportErrorCode.COMPLAINT_ALREADY_EXISTS);
            }

            Map<UUID, Integer> bought = order.getItems().stream()
                    .collect(Collectors.toMap(OrderItem::getId, OrderItem::getQuantity));
            Set<UUID> seen = new HashSet<>();
            for (ComplaintItemRequest i : req.items()) {
                if (!seen.add(i.orderItemId()) || i.quantity() > bought.getOrDefault(i.orderItemId(), 0)) {
                    SupportErrorCode code = SupportErrorCode.COMPLAINT_ITEMS_INVALID;
                    Map<String, Object> data = new HashMap<>();
                    data.put("orderItemId", i.orderItemId());
                    throw new AppException(code, code.getMessage(), data);
                }
                items.add(new ComplaintItem(i.orderItemId(), i.quantity()));
            }
        } else if (req.reason() == RequestReason.LATE_DELIVERY) {
            OrderStatus status = order.getStatus();
            if (status == null || !Set.of(OrderStatus.PENDING, OrderStatus.CONFIRMED,
                    OrderStatus.READY_TO_SHIP, OrderStatus.SHIPPING).contains(status)) {
                throw invalidComplaintStatus(status);
            }
            if (requestRepository.existsByOrderIdAndReasonAndStatusIn(orderId, req.reason(),
                    List.of(RequestStatus.PENDING, RequestStatus.IN_PROGRESS))) {
                throw new AppException(SupportErrorCode.COMPLAINT_ALREADY_EXISTS);
            }
        } else {
            throw new AppException(SupportErrorCode.COMPLAINT_REASON_INVALID);
        }

        if (req.evidenceUrls() != null) {
            req.evidenceUrls().forEach(url -> supportFileService.requireOwned(userId, "evidences", url));
        }

        var saved = requestRepository.save(SupportRequest.builder()
                .orderId(orderId).customerId(customer.getId())
                .type(RequestType.COMPLAINT).reason(req.reason())
                .status(RequestStatus.PENDING)
                .description(req.description())
                .items(items)
                .evidenceUrls(req.evidenceUrls() == null
                        ? new ArrayList<>() : new ArrayList<>(req.evidenceUrls()))
                .build());
        eventPublisher.publishEvent(new SupportRequestCreatedEvent(saved.getId(), order.getCode()));
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional
    public SupportRequestResponse reply(UUID managerId, UUID id, ReplyComplaintRequest req) {
        SupportRequest entity = findClaimed(managerId, id);
        require(entity.getReason() == RequestReason.LATE_DELIVERY);
        entity.setResponseText(req.responseText());
        return finish(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShippingRateResponse> getReplacementRates(UUID id) {
        SupportRequest entity = requestRepository.findById(id)
                .orElseThrow(() -> new AppException(SupportErrorCode.SUPPORT_REQUEST_NOT_FOUND));
        require(entity.getReason() == RequestReason.MISSING_ITEM);
        return orderService.previewReplacementRates(entity.getOrderId(), missing(entity));
    }

    @Override
    @Transactional
    public SupportRequestResponse createReplacement(UUID managerId, UUID id, CreateReplacementRequest req) {
        SupportRequest entity = findClaimed(managerId, id);
        require(entity.getReason() == RequestReason.MISSING_ITEM);
        UUID newOrderId = orderService.createReplacement(entity.getOrderId(), missing(entity),
                req.cause() != ReplacementCause.PACKING_MISSING, req.rateId(), managerId);
        entity.setCause(req.cause());
        entity.setReplacementOrderId(newOrderId);
        return finish(entity);
    }

    @Override
    public SupportRequestResponse getById(UUID id) {
        return requestRepository.findById(id)
                .map(this::enrich)
                .orElseThrow(() -> new AppException(SupportErrorCode.SUPPORT_REQUEST_NOT_FOUND));
    }

    private AppException invalidComplaintStatus(OrderStatus status) {
        SupportErrorCode code = SupportErrorCode.COMPLAINT_ORDER_STATUS_INVALID;
        Map<String, Object> data = new HashMap<>();
        data.put("currentStatus", status);
        return new AppException(code, code.getMessage(), data);
    }

    private boolean isRefundable(Order order) {
        return (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.RETURNED)
                && paymentService.isPaid(order.getId())
                && !requestRepository.existsByOrderIdAndTypeAndStatusNot(
                order.getId(), RequestType.REFUND, RequestStatus.REJECTED);
    }

    private Customer requireOwner(Order order, UUID userId) {
        Customer customer = customerRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(OrderErrorCode.CUSTOMER_NOT_FOUND));
        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(OrderErrorCode.ORDER_NOT_FOUND);
        }
        return customer;
    }

    private SupportRequest findForUpdate(UUID id) {
        return requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(SupportErrorCode.SUPPORT_REQUEST_NOT_FOUND));
    }

    private SupportRequest findClaimed(UUID managerId, UUID id) {
        SupportRequest entity = findForUpdate(id);
        if (entity.getStatus() != RequestStatus.IN_PROGRESS) {
            throw requestStatusError(SupportErrorCode.SUPPORT_REQUEST_NOT_IN_PROGRESS, entity.getStatus());
        }
        if (!managerId.equals(entity.getClaimedBy())) {
            throw new AppException(SupportErrorCode.NOT_CLAIMED_BY_YOU);
        }
        return entity;
    }

    private SupportRequestResponse enrich(SupportRequest entity) {
        SupportRequestResponse b = mapper.toResponse(entity);
        UserSummaryResponse claimer = entity.getClaimedBy() == null
                ? null : userSummaryService.getSummary(entity.getClaimedBy());
        Order order = orderRepository.findById(entity.getOrderId()).orElse(null);
        String orderCode = order == null ? null : order.getCode();
        String customerName = order == null ? null : order.getCustomer().getUser().getFullName();
        return new SupportRequestResponse(b.id(), b.orderId(), b.type(), b.reason(), b.status(),
                b.bankName(), b.accountNumber(), b.accountHolder(), b.refundAmount(),
                b.rejectReason(), b.proofImageUrl(), claimer,
                b.claimedAt(), b.createdAt(), b.resolvedAt(), b.description(), b.responseText(), b.cause(), b.replacementOrderId(), b.evidenceUrls(), b.items(), orderCode, customerName);
    }
    private Map<UUID, Integer> missing(SupportRequest entity) {
        return entity.getItems().stream()
                .collect(Collectors.toMap(ComplaintItem::getOrderItemId, ComplaintItem::getQuantity));
    }

    private SupportRequestResponse finish(SupportRequest entity) {
        entity.setStatus(RequestStatus.COMPLETED);
        publishResolved(entity);
        entity.setResolvedAt(LocalDateTime.now());
        return enrich(requestRepository.save(entity));
    }

    private AppException requestStatusError(SupportErrorCode code, RequestStatus status) {
        Map<String, Object> data = new HashMap<>();
        data.put("currentStatus", status);
        return new AppException(code, code.getMessage(), data);
    }

    private void require(boolean ok) {
        if (!ok) throw new AppException(SupportErrorCode.SUPPORT_REQUEST_TYPE_MISMATCH);
    }

    private void publishResolved(SupportRequest entity) {
        orderRepository.findById(entity.getOrderId()).ifPresent(order -> eventPublisher.publishEvent(new SupportRequestResolvedEvent(
                order.getCustomer().getUser().getUserId(),
                order.getId(),
                order.getCode(),
                entity.getStatus())));
    }
}
