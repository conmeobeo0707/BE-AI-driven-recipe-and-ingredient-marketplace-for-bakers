package com.manhnv.capstonebakerai.order.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.expense.enums.ExpenseCategoryType;
import com.manhnv.capstonebakerai.expense.service.ExpenseVoucherService;
import com.manhnv.capstonebakerai.order.enums.*;
import com.manhnv.capstonebakerai.quote.service.RequestQuoteService;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteCheckoutPrice;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteLinePrice;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuotePricingPreview;
import com.manhnv.capstonebakerai.quote.exception.RequestQuoteErrorCode;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.order.dto.request.*;
import com.manhnv.capstonebakerai.order.dto.response.*;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.entity.OrderItem;
import com.manhnv.capstonebakerai.order.event.OrderCreatedEvent;
import com.manhnv.capstonebakerai.order.event.OrderStatusChangedEvent;
import com.manhnv.capstonebakerai.order.exception.OrderErrorCode;
import com.manhnv.capstonebakerai.order.mapper.OrderMapper;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import com.manhnv.capstonebakerai.payment.service.PaymentService;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductUnitRepository;
import com.manhnv.capstonebakerai.product.service.ProductPricing;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.shipment.service.ShipmentService;
import com.manhnv.capstonebakerai.shipment.service.ShippingRateService;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.repository.SupportRequestRepository;
import com.manhnv.capstonebakerai.support.service.SupportRequestService;
import com.manhnv.capstonebakerai.voucher.dto.request.ValidateVoucherRequest;
import com.manhnv.capstonebakerai.voucher.dto.response.VoucherPreviewResponse;
import com.manhnv.capstonebakerai.voucher.service.VoucherService;
import com.manhnv.capstonebakerai.warehouse.dto.StockLine;
import com.manhnv.capstonebakerai.warehouse.service.InventoryService;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import jakarta.persistence.criteria.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.IsoFields;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class OrderServiceImpl implements OrderService {

    OrderRepository orderRepository;
    CustomerRepository customerRepository;
    ProductRepository productRepository;
    ProductUnitRepository productUnitRepository;
    OrderMapper mapper;
    ShipmentService shipmentService;
    ShippingRateService shippingRateService;
    PaymentService paymentService;
    VoucherService voucherService;
    OrderHistoryService historyService;
    InventoryService inventoryService;
    LoyaltyService loyaltyService;
    ApplicationEventPublisher eventPublisher;
    UserSummaryService userSummaryService;
    RequestQuoteService requestQuoteService;
    ExpenseVoucherService expenseVoucherService;
    SupportRequestRepository supportRequestRepository;

    private OrderResponse enrich(Order order) {
        OrderResponse base = mapper.toResponse(order);
        UserSummaryResponse creator = userSummaryService.getSummary(order.getCreatedBy());
        return new OrderResponse(base.id(), base.code(), base.customerId(), creator, base.status(), base.paymentMethod(),
                base.productsPrice(), base.shippingFee(), base.discountPercent(), base.discountAmount(), base.voucherCode(),
                base.voucherDiscountAmount(), base.total(), base.revenue(), base.note(), base.receiverName(),
                base.receiverPhone(), base.provinceCode(), base.districtCode(), base.wardCode(), base.addressDetail(),
                base.fullAddress(), base.cancelReason(), base.carrierName(), base.shippingService(), base.cancelledAt(),
                base.deliveredAt(), base.receivedConfirmedAt(), base.createdAt(), base.items(), base.type(), base.originalOrderId());
    }

    @Override
    @Transactional
    public OrderResponse createForCustomer(UUID userId, CreateOrderRequest request) {
        Customer customer = findCustomerByUserId(userId);
        Order order = buildOrder(customer, userId, request, BigDecimal.ZERO, null);
        Order saved = saveWithPayment(order);
        return enrich(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> getMyOrders(UUID userId, OrderStatus status, Pageable pageable) {
        Customer customer = findCustomerByUserId(userId);
        return orderRepository.findAll(spec(customer.getId(), status, null), pageable)
                .map(mapper::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getMyOrder(UUID userId, UUID orderId) {
        return enrich(findOwnedOrder(userId, orderId));
    }

    @Override
    @Transactional(readOnly = true)
    public OrderTrackingResponse trackMyOrder(UUID userId, UUID orderId) {
        return mapper.toTracking(findOwnedOrder(userId, orderId));
    }

    @Override
    @Transactional
    public OrderResponse cancelByCustomer(UUID userId, UUID orderId, CancelOrderRequest request) {
        Customer customer = findCustomerByUserId(userId);
        Order order = requireOwner(findForUpdate(orderId), customer);
        if (order.isReplacement() || !order.getStatus().isCancellableByCustomer()) {
            throw new AppException(OrderErrorCode.ORDER_CANNOT_CANCEL);
        }
        applyCancel(order, request, true);
        return enrich(orderRepository.save(order));
    }

    @Override
    @Transactional
    public OrderResponse confirmReceived(UUID userId, UUID orderId) {
        Order order = findOwnedOrder(userId, orderId);
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new AppException(OrderErrorCode.ORDER_NOT_DELIVERED);
        }
        if (order.getReceivedConfirmedAt() == null) {
            order.setReceivedConfirmedAt(LocalDateTime.now());
            historyService.record(order.getId(), OrderHistoryAction.RECEIVED_CONFIRMED, OrderStatus.DELIVERED, OrderStatus.DELIVERED, null);
        }
        return enrich(orderRepository.save(order));
    }

    @Override
    @Transactional
    public void syncStatusFromShipment(UUID orderId, OrderStatus next) {
        Order order = findOrThrow(orderId);
        if (order.getStatus() == next) return;
        applyTransition(order, next, "Đồng bộ từ đơn vị vận chuyển");
        orderRepository.save(order);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markPaidOrderPending(UUID orderId) {
        Order order = findForUpdate(orderId);
        if (order.getStatus() == OrderStatus.PENDING) return;
        if (order.getStatus() != OrderStatus.AWAITING_PAYMENT) {
            log.warn("Order {} is {} but payment PAID, check manually", order.getCode(), order.getStatus());
            return;
        }
        applyTransition(order, OrderStatus.PENDING, "Thanh toán PAYOS thành công");
        orderRepository.save(order);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShippingRateResponse> previewShippingRates(ShippingRatesRequest request) {
        List<ResolvedLine> lines = resolveLines(request.items(), request.paymentMethod());
        return rates(request.provinceCode(), request.districtCode(), request.wardCode(), request.paymentMethod(), lines);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShippingRateResponse> previewQuoteShippingRates(UUID staffUserId, boolean manager, QuoteShippingRatesRequest request) {
        RequestQuotePricingPreview preview = requireCurrentQuotePrice(request.priceToken(),
                requestQuoteService.previewOrderPricing(request.requestQuoteId(), staffUserId, manager, request.paymentMethod()));
        List<OrderItemRequest> items = preview.items().stream()
                .map(line -> new OrderItemRequest(line.productUnitId(), line.quantity())).toList();
        return rates(request.provinceCode(), request.districtCode(), request.wardCode(), request.paymentMethod(),
                resolveLines(items, request.paymentMethod(), preview));
    }

    private List<ShippingRateResponse> rates(String province, String district, String ward, PaymentMethod method,
            List<ResolvedLine> lines) {
        int totalWeightGram = lines.stream()
                .mapToInt(l -> l.weightGram() * l.quantity())
                .sum();

        BigDecimal productsPrice = lines.stream()
                .map(ResolvedLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal cod = method == PaymentMethod.COD
                ? productsPrice : BigDecimal.ZERO;

        return shippingRateService.getRates(province, district, ward, totalWeightGram, cod, productsPrice);
    }

    @Override
    @Transactional(readOnly = true)
    public VoucherPreviewResponse previewVoucher(UUID userId, ValidateVoucherRequest request) {
        Customer customer = findCustomerByUserId(userId);
        BigDecimal productPrices = resolveLines(request.items(), PaymentMethod.PAYOS).stream().map(ResolvedLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return voucherService.calculate(request.voucherCode(), customer.getId(), productPrices);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderHistoryResponse> getMyOrderHistory(UUID userId, UUID orderId) {
        findOwnedOrder(userId, orderId);
        return historyService.getForCustomer(orderId);
    }

    @Override
    @Transactional(readOnly = true)
    public ExpectedPointsResponse previewExpectedPoints(UUID userId, PreviewPointsRequest request) {
        Customer customer = findCustomerByUserId(userId);

        BigDecimal productsPrice = resolveLines(request.items(), PaymentMethod.PAYOS).stream().map(ResolvedLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal voucherDiscount = BigDecimal.ZERO;
        String code = request.voucherCode();
        if (code != null && !code.isBlank()) {
            voucherDiscount = voucherService
                    .calculate(code, customer.getId(), productsPrice)
                    .discountAmount();
        }

        BigDecimal pointBase = productsPrice.subtract(voucherDiscount).max(BigDecimal.ZERO);
        int points = loyaltyService.expectedOrderPoints(customer.getId(), pointBase);
        return new ExpectedPointsResponse(points, pointBase);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShippingRateResponse> previewReplacementRates(UUID originalId, Map<UUID, Integer> missing) {
        Order src = findOrThrow(originalId);
        List<OrderItem> items = replacementItems(src, missing);
        return shippingRateService.getRates(src.getProvinceCode(), src.getDistrictCode(), src.getWardCode(),
                items.stream().mapToInt(i -> i.getWeightGram() * i.getQuantity()).sum(),
                BigDecimal.ZERO, declaredValue(src, missing));
    }

    @Override
    @Transactional
    public UUID createReplacement(UUID originalId, Map<UUID, Integer> missing, boolean deductStock,
                                  String rateId, UUID managerId) {
        Order src = findOrThrow(originalId);
        Order order = Order.builder()
                .code(generateCode()).type(OrderType.REPLACEMENT).originalOrderId(src.getId())
                .customer(src.getCustomer()).createdBy(managerId)
                .paymentMethod(PaymentMethod.COD).status(OrderStatus.PENDING)
                .stockDeducted(deductStock).declaredValue(declaredValue(src, missing))
                .receiverName(src.getReceiverName()).receiverPhone(src.getReceiverPhone())
                .provinceCode(src.getProvinceCode()).districtCode(src.getDistrictCode())
                .wardCode(src.getWardCode()).addressDetail(src.getAddressDetail())
                .fullAddress(src.getFullAddress())
                .build();
        replacementItems(src, missing).forEach(order::addItem);

        ShippingRateResponse rate = shippingRateService.requireRate(
                order.getProvinceCode(), order.getDistrictCode(), order.getWardCode(),
                order.totalWeightGram(), BigDecimal.ZERO, order.getDeclaredValue(), rateId);
        order.setShippingRateId(rate.id());
        order.setCarrierName(rate.carrierName());
        order.setShippingService(rate.service());
        order.setShopShippingCost(rate.totalFee());

        Order saved = orderRepository.save(order);
        historyService.record(saved.getId(), OrderHistoryAction.CREATED, null,
                OrderStatus.PENDING, "Đơn giao bù cho " + src.getCode());
        if (deductStock) deductStock(saved);
        eventPublisher.publishEvent(new OrderCreatedEvent(saved.getId(), saved.getCode()));
        return saved.getId();
    }

    @Override
    @Transactional
    public OrderResponse createByStaff(UUID staffUserId, boolean manager, StaffCreateOrderRequest request) {
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new AppException(OrderErrorCode.CUSTOMER_NOT_FOUND));
        BigDecimal discount = request.discountPercent() != null
                ? request.discountPercent()
                : BigDecimal.ZERO;
        RequestQuotePricingPreview quotePrice = null;
        if (request.requestQuoteId() != null) {
            if (discount.signum() != 0) throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_MANUAL_DISCOUNT);
            quotePrice = requireCurrentQuotePrice(request.priceToken(), requestQuoteService.priceForOrder(
                    request.requestQuoteId(), customer.getId(), staffUserId, manager, request.order()));
        }
        Order order = buildOrder(customer, staffUserId, request.order(), discount, quotePrice);
        Order saved = saveWithPayment(order);
        if (request.requestQuoteId() != null) {
            requestQuoteService.linkOrder(request.requestQuoteId(), saved.getId(), customer.getId(), staffUserId, manager);
        }
        return enrich(saved);
    }

    private RequestQuotePricingPreview requireCurrentQuotePrice(String priceToken, RequestQuoteCheckoutPrice current) {
        if (current.pricingPreview().productsTotal() == null || current.pricingPreview().items().isEmpty()) {
            throw new AppException(OrderErrorCode.PRODUCT_NOT_AVAILABLE);
        }
        if (!current.priceToken().equals(priceToken)) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_PRICE_CHANGED,
                    RequestQuoteErrorCode.REQUEST_QUOTE_PRICE_CHANGED.getMessage(), current);
        }
        return current.pricingPreview();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> getAllForStaff(OrderStatus status, PaymentMethod paymentMethod, Pageable pageable) {
        Specification<Order> s = spec(null, status, paymentMethod);
        if (status == null) {
            s = s.and((root, q, cb) -> cb.notEqual(root.get("status"), OrderStatus.AWAITING_PAYMENT));
        }
        return orderRepository.findAll(s, pageable).map(mapper::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getForStaff(UUID orderId) {
        return enrich(findOrThrow(orderId));
    }

    @Override
    @Transactional
    public OrderResponse updateStatus(UUID orderId, OrderStatus next) {
        if (next == OrderStatus.CANCELLED) {
            throw new AppException(OrderErrorCode.ORDER_USE_CANCEL_ENDPOINT);
        }
        Order order = findOrThrow(orderId);
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            throw new AppException(OrderErrorCode.ORDER_PAYMENT_REQUIRED);
        }
        applyTransition(order, next, null);
        return enrich(orderRepository.save(order));
    }

    @Override
    @Transactional
    public OrderResponse cancelByStaff(UUID orderId, CancelOrderRequest request) {
        Order order = findForUpdate(orderId);
        if (!order.getStatus().isCancellableByStaff()) {
            throw new AppException(OrderErrorCode.ORDER_CANNOT_CANCEL);
        }
        applyCancel(order, request, false);
        return enrich(orderRepository.save(order));
    }

    @Override
    @Transactional(readOnly = true)
    public RevenueReportResponse getRevenueReport(RevenuePeriodType type, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new AppException(OrderErrorCode.INVALID_DATE_RANGE);
        }
        List<Order> orders = orderRepository.findByStatusAndTypeAndDeliveredAtGreaterThanEqualAndDeliveredAtLessThan(
                OrderStatus.DELIVERED, OrderType.NORMAL,
                VnTime.startOfDayUtc(from), VnTime.startOfDayUtc(to.plusDays(1)));

        Function<LocalDate, String> keyOf = switch (type) {
            case DAY -> LocalDate::toString;
            case WEEK -> d -> d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
            case MONTH -> d -> YearMonth.from(d).toString();
        };

        Map<String, List<Order>> grouped = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            grouped.putIfAbsent(keyOf.apply(d), new ArrayList<>());
        }
        orders.forEach(o -> grouped
                .get(keyOf.apply(VnTime.toVn(o.getDeliveredAt()).toLocalDate()))
                .add(o));

        List<RevenueReportResponse.RevenuePoint> points = grouped.entrySet().stream()
                .map(e -> new RevenueReportResponse.RevenuePoint(
                        e.getKey(), sumRevenue(e.getValue()), e.getValue().size()))
                .toList();

        return new RevenueReportResponse(type, from, to, sumRevenue(orders), orders.size(), points);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderHistoryStaffResponse> getOrderHistoryForStaff(UUID orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new AppException(OrderErrorCode.ORDER_NOT_FOUND);
        }
        return historyService.getForStaff(orderId);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderStatusSummaryResponse getStatusSummaryForStaff() {
        long totalOrders = orderRepository.count();
        long pendingApproval = orderRepository.countByStatusIn(
                List.of(OrderStatus.AWAITING_PAYMENT, OrderStatus.PENDING));
        long shipping = orderRepository.countByStatusIn(
                List.of(OrderStatus.READY_TO_SHIP, OrderStatus.SHIPPING));
        long completed = orderRepository.countByStatusIn(List.of(OrderStatus.DELIVERED));

        return new OrderStatusSummaryResponse(totalOrders, pendingApproval, shipping, completed);
    }

    private Order buildOrder(Customer customer, UUID createdBy, CreateOrderRequest request, BigDecimal discountPercent,
            RequestQuotePricingPreview quotePrice) {
        Order order = Order.builder()
                .code(generateCode())
                .customer(customer)
                .createdBy(createdBy)
                .paymentMethod(request.paymentMethod())
                .note(request.note())
                .receiverName(request.receiverName())
                .receiverPhone(request.receiverPhone())
                .provinceCode(request.provinceCode())
                .districtCode(request.districtCode())
                .wardCode(request.wardCode())
                .fullAddress(request.fullAddress())
                .addressDetail(request.addressDetail())
                .discountPercent(discountPercent)
                .status(request.paymentMethod() == PaymentMethod.PAYOS ? OrderStatus.AWAITING_PAYMENT : OrderStatus.PENDING)
                .build();

        addItems(order, resolveLines(request.items(), request.paymentMethod(), quotePrice));
        order.recalculateTotals();
        applyVoucher(order, customer, request.voucherCode());
        applyShipping(order, request.shippingRateId());
        return order;
    }

    private void applyVoucher(Order order, Customer customer, String voucherCode) {
        if (voucherCode == null || voucherCode.isBlank()) return;
        VoucherPreviewResponse preview = voucherService.calculate(voucherCode, customer.getId(), order.amountAfterDiscount());
        order.applyVoucher(preview.voucherId(), preview.code(), preview.discountAmount());
    }

    private record ResolvedLine(Product product, ProductUnit unit, int quantity,
                                int weightGram, BigDecimal unitPrice, BigDecimal lineTotal,
                                int expiryDiscountQuantity, BigDecimal expiryDiscountUnitPrice,
                                LocalDate expiryDiscountUntil, RequestQuoteLinePrice quotePrice) {}

    private List<ResolvedLine> resolveLines(List<OrderItemRequest> lines, PaymentMethod paymentMethod) {
        return resolveLines(lines, paymentMethod, null);
    }

    private List<ResolvedLine> resolveLines(List<OrderItemRequest> lines, PaymentMethod paymentMethod,
            RequestQuotePricingPreview preview) {
        Map<UUID, RequestQuoteLinePrice> quotePrices = preview == null ? Map.of() : preview.items().stream()
                .collect(Collectors.toMap(RequestQuoteLinePrice::productUnitId, Function.identity()));
        List<UUID> unitIds = lines.stream().map(OrderItemRequest::productUnitId).distinct().toList();
        Map<UUID, ProductUnit> units = productUnitRepository.findAllById(unitIds).stream()
                .collect(Collectors.toMap(ProductUnit::getUnitId, Function.identity()));

        List<UUID> productIds = units.values().stream().map(ProductUnit::getProductId).distinct().toList();
        Map<UUID, Product> products = productRepository.findAllById(productIds).stream()
                .collect(Collectors.toMap(Product::getProductId, Function.identity()));

        LocalDateTime now = VnTime.nowUtc();
        LocalDate saleThrough = paymentMethod == PaymentMethod.PAYOS
                ? VnTime.toVnDate(InventoryService.orderReservationDeadline(now)) : VnTime.toVnDate(now);
        Map<UUID, BigDecimal> expiryRemaining = new HashMap<>();
        List<ResolvedLine> result = new ArrayList<>();
        for (OrderItemRequest line : lines) {
            ProductUnit unit = units.get(line.productUnitId());
            if (unit == null) throw lineError(OrderErrorCode.PRODUCT_UNIT_NOT_FOUND, line.productUnitId(), null);

            Product product = products.get(unit.getProductId());
            if (product == null || product.getStatus() != ProductStatus.ACTIVE
                    || unit.getStatus() != UnitStatus.ACTIVE || !unit.isSale()) {
                throw lineError(OrderErrorCode.PRODUCT_NOT_AVAILABLE, line.productUnitId(), product);
            }

            Integer weight = unit.getWeightGram();
            if (weight == null || weight <= 0) {
                throw lineError(OrderErrorCode.PRODUCT_WEIGHT_MISSING, line.productUnitId(), product);
            }

            if (preview != null) {
                RequestQuoteLinePrice price = quotePrices.get(line.productUnitId());
                if (price == null || price.quantity() != line.quantity()) {
                    throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_ITEMS_MISMATCH);
                }
                result.add(new ResolvedLine(product, unit, line.quantity(), weight, price.unitPrice(), price.lineTotal(),
                        price.expiryDiscountQuantity(), price.expiryDiscountUnitPrice(), price.expiryDiscountUntil(), price));
                continue;
            }
            BigDecimal unitPrice = ProductPricing.discountedUnitPrice(unit.getSellingPrice(), product.getDiscountPercent());
            BigDecimal quantity = BigDecimal.valueOf(line.quantity());
            BigDecimal expiryPrice = ProductPricing.expiryDiscountUnitPrice(product, unit);
            LocalDate expiryUntil = null;
            BigDecimal expiryQuantity = BigDecimal.ZERO;
            if (expiryPrice != null) {
                LocalDate until = VnTime.toVnDate(now).plusDays(product.getExpiryDiscountWithinDays());
                expiryRemaining.computeIfAbsent(product.getProductId(), id ->
                        inventoryService.expiryDiscountQuantity(id, saleThrough, now, until));
                expiryQuantity = ProductPricing.takeDiscountedQuantity(expiryRemaining, product.getProductId(),
                        unit.getConversionFactor(), quantity);
                if (expiryQuantity.signum() > 0) expiryUntil = until;
            }
            BigDecimal lineTotal = ProductPricing.lineTotal(unitPrice, expiryPrice, quantity, expiryQuantity);
            result.add(new ResolvedLine(product, unit, line.quantity(), weight, unitPrice, lineTotal,
                    expiryQuantity.intValueExact(), expiryUntil == null ? null : expiryPrice, expiryUntil, null));
        }
        return result;
    }

    private void addItems(Order order, List<ResolvedLine> lines) {
        BigDecimal productsPrice = BigDecimal.ZERO;
        for (ResolvedLine l : lines) {
            RequestQuoteLinePrice price = l.quotePrice();
            order.addItem(OrderItem.builder()
                    .productId(l.product().getProductId())
                    .productUnitId(l.unit().getUnitId())
                    .productName(l.product().getName())
                    .sku(l.product().getSku())
                    .unitName(l.unit().getUnitName())
                    .quantity(l.quantity())
                    .weightGram(l.weightGram())
                    .unitPrice(l.unitPrice())
                    .lineTotal(l.lineTotal())
                    .wholesaleMinBaseQuantity(price == null ? null : price.wholesaleMinBaseQuantity())
                    .wholesaleDiscountPercent(price == null ? null : price.wholesaleDiscountPercent())
                    .appliedDiscountPercent(price == null ? null : price.appliedDiscountPercent())
                    .originalUnitPrice(price == null ? null : price.originalUnitPrice())
                    .expiryDiscountQuantity(l.expiryDiscountQuantity() == 0 ? null : l.expiryDiscountQuantity())
                    .expiryDiscountUnitPrice(l.expiryDiscountUnitPrice())
                    .expiryDiscountBaseQuantity(l.expiryDiscountUntil() == null ? null
                            : l.unit().getConversionFactor().multiply(BigDecimal.valueOf(l.expiryDiscountQuantity())))
                    .expiryDiscountUntil(l.expiryDiscountUntil())
                    .build());
            productsPrice = productsPrice.add(l.lineTotal());
        }
        order.setProductsPrice(productsPrice);
    }

    private Order saveWithPayment(Order order) {
        Order saved = orderRepository.save(order);

        historyService.record(saved.getId(), OrderHistoryAction.CREATED, null, saved.getStatus(), saved.getCreatedBy().equals(saved.getCustomer().getUser().getUserId()) ? null : "Nhân viên tạo đơn hộ khách");

        if (saved.getVoucherId() != null) {
            voucherService.consume(saved.getVoucherId(), saved.getCustomer().getId(), saved.getId(), saved.getVoucherDiscountAmount());
        }

        if (saved.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            inventoryService.prepareOrderReservation(saved.getId(), stockLines(saved));
        }
        paymentService.createPending(saved.getId(), saved.getPaymentMethod(), saved.getTotal());

        // Notification Configure
        if (saved.getStatus() == OrderStatus.PENDING) {
            // DEDCUT STOCK
            deductStock(saved);
            eventPublisher.publishEvent(new OrderCreatedEvent(saved.getId(), saved.getCode()));
        }
        return saved;
    }

    private void applyShipping(Order order, String rateId) {
        ShippingRateResponse rate = shippingRateService.requireRate(
                order.getProvinceCode(), order.getDistrictCode(), order.getWardCode(),
                order.totalWeightGram(), estimateCod(order), order.getProductsPrice(), rateId);
        order.setShippingRateId(rate.id());
        order.setCarrierName(rate.carrierName());
        order.setShippingService(rate.service());
        order.setShippingFee(rate.totalFee().add(rate.codFee() != null ? rate.codFee() : BigDecimal.ZERO));
        order.recalculateTotals();
    }

    private BigDecimal estimateCod(Order order) {
        return order.getPaymentMethod() == PaymentMethod.COD ? order.getProductsPrice() : BigDecimal.ZERO;
    }

    /** Line-level error naming the unit (and product, when it still exists) the client should fix. */
    private static AppException lineError(OrderErrorCode code, UUID productUnitId, Product product) {
        Map<String, Object> data = new HashMap<>();
        data.put("productUnitId", productUnitId);
        if (product != null) {
            data.put("productName", product.getName());
        }
        return new AppException(code, code.getMessage(), data);
    }

    private void applyTransition(Order order, OrderStatus next, String note) {
        if (!order.getStatus().canTransitionTo(next)) {
            OrderErrorCode code = OrderErrorCode.ORDER_INVALID_STATUS_TRANSITION;
            throw new AppException(code, code.getMessage(),
                    Map.of("currentStatus", order.getStatus(), "nextStatus", next));
        }
        OrderStatus previous = order.getStatus();

        switch (next) {
            case PENDING -> deductStock(order);
            case CONFIRMED -> shipmentService.createForOrder(order);
            case SHIPPING -> {
                if (order.isReplacement()) {
                    expenseVoucherService.createByType(order.getCreatedBy(), ExpenseCategoryType.SHIPPING,
                            order.getShopShippingCost(), "Phí ship đơn bù " + order.getCode());
                }
            }
            case DELIVERED -> {
                order.setDeliveredAt(LocalDateTime.now());
                order.setRevenue(order.getProductsPrice()
                        .subtract(order.getDiscountAmount())
                        .subtract(order.getVoucherDiscountAmount()));
                if (order.getPaymentMethod() == PaymentMethod.COD && !order.isReplacement()) {
                    paymentService.settleCod(order);
                }
            }
            case RETURNED -> {
                if (order.isStockDeducted()) inventoryService.restockForOrder(order.getId());
            }
            default -> { }
        }
        order.setStatus(next);

        historyService.record(order.getId(), OrderHistoryAction.STATUS_CHANGED, previous, next, note);

        // Notification configure
        if (next == OrderStatus.PENDING) {
            eventPublisher.publishEvent(new OrderCreatedEvent(order.getId(), order.getCode()));
        } else {
            eventPublisher.publishEvent(new OrderStatusChangedEvent(
                    order.getId(), order.getCode(),
                    order.getCustomer().getUser().getUserId(),
                    next, false
            ));
        }
    }

    private void applyCancel(Order order, CancelOrderRequest request, boolean byCustomer) {
        OrderStatus previous = order.getStatus();
        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelledAt(LocalDateTime.now());
        order.setCancelReason(request != null ? request.reason() : null);
        historyService.record(order.getId(), OrderHistoryAction.CANCELLED, previous, OrderStatus.CANCELLED, order.getCancelReason());
        if (previous != OrderStatus.AWAITING_PAYMENT && order.isStockDeducted()) {
            inventoryService.restockForOrder(order.getId());
        }
        if (previous != OrderStatus.PENDING && previous != OrderStatus.AWAITING_PAYMENT) {
            shipmentService.cancelForOrder(order.getId());
        }
        if (order.isReplacement()) {
            supportRequestRepository.findByReplacementOrderId(order.getId()).ifPresent(r -> {
                r.setStatus(RequestStatus.IN_PROGRESS);
                r.setReplacementOrderId(null);
                r.setResolvedAt(null);
            });
        }
        voucherService.refund(order.getId());
        requestQuoteService.reopenForCancelledOrder(order.getId(), byCustomer);
        paymentService.onOrderCancelled(order);
        if (previous == OrderStatus.AWAITING_PAYMENT) {
            inventoryService.releaseOrderReservation(order.getId());
        }
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                order.getId(), order.getCode(),
                order.getCustomer().getUser().getUserId(),
                OrderStatus.CANCELLED, byCustomer
        ));
    }

    private Specification<Order> spec(UUID customerId, OrderStatus status, PaymentMethod paymentMethod) {
        return ((root, query, criteriaBuilder) -> {
            List<Predicate> ps = new ArrayList<>();
            if (customerId != null) ps.add((Predicate) criteriaBuilder.equal(root.get("customer").get("id"), customerId));
            if (status != null) ps.add((Predicate) criteriaBuilder.equal(root.get("status"), status));
            if (paymentMethod != null) ps.add((Predicate) criteriaBuilder.equal(root.get("paymentMethod"), paymentMethod));
            return criteriaBuilder.and(ps.toArray(new Predicate[0]));
        });
    }

    private BigDecimal sumRevenue(List<Order> orders) {
        return orders.stream().map(o -> o.getRevenue() != null ? o.getRevenue() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Customer findCustomerByUserId(UUID userId) {
        return customerRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(OrderErrorCode.CUSTOMER_NOT_FOUND));
    }

    private Order findOrThrow(UUID id) {
        return orderRepository.findWithItemsById(id)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
    }
    private Order findOwnedOrder(UUID userId, UUID orderId) {
        Customer customer = findCustomerByUserId(userId);
        return requireOwner(findOrThrow(orderId), customer);
    }

    private Order findForUpdate(UUID id) {
        return orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
    }

    private Order requireOwner(Order order, Customer customer) {
        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(OrderErrorCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    private String generateCode() {
        String code;
        do {
            code = "OD-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        } while (orderRepository.existsByCode(code));
        return code;
    }

    private void deductStock(Order order) {
        inventoryService.deductForOrder(order.getId(), stockLines(order));
    }

    private List<StockLine> stockLines(Order order) {
        return order.getItems().stream()
                .map(OrderItem::toStockLine).toList();
    }

    private List<OrderItem> replacementItems(Order src, Map<UUID, Integer> missing) {
        return src.getItems().stream()
                .filter(i -> missing.containsKey(i.getId()))
                .map(i -> OrderItem.builder()
                        .productId(i.getProductId()).productUnitId(i.getProductUnitId())
                        .productName(i.getProductName()).sku(i.getSku()).unitName(i.getUnitName())
                        .quantity(missing.get(i.getId())).weightGram(i.getWeightGram())
                        .unitPrice(BigDecimal.ZERO).lineTotal(BigDecimal.ZERO)
                        .build())
                .toList();
    }

    private BigDecimal declaredValue(Order src, Map<UUID, Integer> missing) {
        return src.getItems().stream()
                .filter(i -> missing.containsKey(i.getId()))
                .map(i -> i.getUnitPrice().multiply(BigDecimal.valueOf(missing.get(i.getId()))))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

}
