package com.manhnv.capstonebakerai.quote.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.order.dto.request.CreateOrderRequest;
import com.manhnv.capstonebakerai.order.dto.request.OrderItemRequest;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.enums.PaymentMethod;
import com.manhnv.capstonebakerai.order.mapper.OrderMapper;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductUnitRepository;
import com.manhnv.capstonebakerai.quote.dto.request.MarkOrderedRequest;
import com.manhnv.capstonebakerai.quote.dto.request.RejectRequestQuoteRequest;
import com.manhnv.capstonebakerai.quote.dto.request.RequestQuoteItemRequest;
import com.manhnv.capstonebakerai.quote.dto.request.RequestQuoteRequest;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteCheckoutPrice;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteOrderPricing;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuotePricingPreview;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteResponse;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteStaffSummaryResponse;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteSummaryResponse;
import com.manhnv.capstonebakerai.quote.entity.RequestQuote;
import com.manhnv.capstonebakerai.quote.entity.RequestQuoteDetail;
import com.manhnv.capstonebakerai.quote.enums.RequestQuoteStatus;
import com.manhnv.capstonebakerai.quote.event.RequestQuoteCreatedEvent;
import com.manhnv.capstonebakerai.quote.event.RequestQuoteReopenedEvent;
import com.manhnv.capstonebakerai.quote.event.RequestQuoteStatusChangedEvent;
import com.manhnv.capstonebakerai.quote.exception.RequestQuoteErrorCode;
import com.manhnv.capstonebakerai.quote.mapper.QuoteLookup;
import com.manhnv.capstonebakerai.quote.mapper.RequestQuoteMapper;
import com.manhnv.capstonebakerai.quote.repository.RequestQuoteRepository;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import com.manhnv.capstonebakerai.warehouse.service.InventoryService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RequestQuoteServiceImpl implements RequestQuoteService {

    RequestQuoteRepository repository;
    CustomerRepository customerRepository;
    ProductRepository productRepository;
    ProductUnitRepository productUnitRepository;
    RequestQuoteMapper mapper;
    ApplicationEventPublisher eventPublisher;
    UserSummaryService userSummaryService;
    OrderRepository orderRepository;
    OrderMapper orderMapper;
    RequestQuotePricingService pricingService;


    @Override
    @Transactional
    public RequestQuoteResponse create(UUID userId, RequestQuoteRequest request) {
        Customer customer = findCustomerByUserId(userId);
        RequestQuote q = RequestQuote.builder()
                .customer(customer)
                .contactPhone(request.contactPhone())
                .contactName(request.contactName())
                .content(request.content())
                .status(RequestQuoteStatus.PENDING)
                .build();
        applyItems(q, request.items());
        RequestQuote saved = repository.save(q);

        // Notification Configure
        eventPublisher.publishEvent(new RequestQuoteCreatedEvent(
                saved.getId(),
                saved.getContactName(),
                saved.getContactPhone()
        ));
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RequestQuoteSummaryResponse> getMine(UUID userId, RequestQuoteStatus status, Pageable pageable) {
        Customer customer = findCustomerByUserId(userId);
        return toSummaryPage(repository.findAll(spec(customer.getId(), status), pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public RequestQuoteResponse getMine(UUID userId, UUID id) {
        return toResponse(findOwned(userId, id, false));
    }

    @Override
    @Transactional
    public RequestQuoteResponse updateMine(UUID userId, UUID id, RequestQuoteRequest request) {
        RequestQuote q = findOwned(userId, id, true);
        if (!q.getStatus().isEditableByCustomer()) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_CANNOT_EDIT);
        }
        q.setContactPhone(request.contactPhone());
        q.setContactName(request.contactName());
        q.setContent(request.content());
        q.getDetails().clear();                 // orphanRemoval sẽ xóa các dòng cũ
        applyItems(q, request.items());
        return toResponse(repository.save(q));
    }

    @Override
    @Transactional
    public RequestQuoteResponse cancelMine(UUID userId, UUID id) {
        RequestQuote q = findOwned(userId, id, true);
        if (!q.getStatus().isCancellableByCustomer()) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_CANNOT_CANCEL);
        }
        q.setStatus(RequestQuoteStatus.CANCELLED);
        RequestQuote saved = repository.save(q);
        publishStatusChanged(saved, true);
        return toResponse(saved);
    }

    // ===== Staff / Manager =====

    @Override
    @Transactional(readOnly = true)
    public Page<RequestQuoteSummaryResponse> getAll(RequestQuoteStatus status, Pageable pageable) {
        return toSummaryPage(repository.findAll(spec(null, status), pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public RequestQuoteResponse getForStaff(UUID id) {
        return toResponse(findOrThrow(id));
    }

    @Override
    @Transactional
    public RequestQuoteResponse claim(UUID id, UUID staffUserId) {
        int updated = repository.claim(id, RequestQuoteStatus.PENDING,
                RequestQuoteStatus.IN_PROGRESS, staffUserId, LocalDateTime.now());
        if (updated == 0) {
            if (!repository.existsById(id)) {
                throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_FOUND);
            }
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_ALREADY_HANDLED);
        }
        RequestQuote q = findOrThrow(id);
        publishStatusChanged(q, false);
        return toResponse(q);
    }

    @Override
    @Transactional
    public RequestQuoteResponse markOrdered(UUID id, UUID staffUserId, boolean manager, MarkOrderedRequest request) {
        RequestQuote q = lockQuote(id);
        assertHandler(q, staffUserId, manager);
        transition(q, RequestQuoteStatus.ORDERED);
        if (request != null) q.setResultNote(request.resultNote());
        RequestQuote saved = repository.save(q);
        publishStatusChanged(saved, false);
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public RequestQuoteCheckoutPrice previewOrderPricing(UUID id, UUID staffUserId, boolean manager, PaymentMethod paymentMethod) {
        RequestQuote quote = findOrThrow(id);
        requireOrderableQuote(quote, staffUserId, manager);
        return checkoutPrice(quote, paymentMethod);
    }

    @Override
    @Transactional
    public RequestQuoteCheckoutPrice priceForOrder(UUID id, UUID customerId, UUID staffUserId, boolean manager,
            CreateOrderRequest request) {
        RequestQuote quote = loadForOrderLink(id, customerId, staffUserId, manager);
        Map<UUID, Integer> originals = quote.getDetails().stream().collect(Collectors.toMap(
                RequestQuoteDetail::getProductUnitId, RequestQuoteDetail::getQuantity));
        if (originals.size() != request.items().size()) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_ITEMS_MISMATCH);
        }
        for (OrderItemRequest item : request.items()) {
            if (!Objects.equals(originals.remove(item.productUnitId()), item.quantity())) {
                throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_ITEMS_MISMATCH);
            }
        }
        return checkoutPrice(quote, request.paymentMethod());
    }

    private RequestQuoteCheckoutPrice checkoutPrice(RequestQuote quote, PaymentMethod paymentMethod) {
        LocalDateTime now = VnTime.nowUtc();
        RequestQuotePricingPreview preview = pricingService.preview(quote.getDetails(), lookup(quote), now,
                VnTime.toVnDate(InventoryService.orderReservationDeadline(now)));
        // Include the price of each allocation, even if two price changes cancel out in the total.
        StringBuilder fingerprint = new StringBuilder().append(quote.getId()).append('|').append(paymentMethod);
        preview.items().forEach(line -> fingerprint.append('|').append(line.productUnitId())
                .append(':').append(line.quantity()).append(':').append(line.requestedBaseQuantity())
                .append(':').append(line.originalUnitPrice()).append(':').append(line.unitPrice())
                .append(':').append(line.wholesaleMinBaseQuantity()).append(':').append(line.wholesaleDiscountPercent())
                .append(':').append(line.appliedDiscountPercent()).append(':').append(line.expiryDiscountQuantity())
                .append(':').append(line.expiryDiscountUnitPrice()).append(':').append(line.expiryDiscountUntil()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(fingerprint.toString().getBytes(StandardCharsets.UTF_8));
            return new RequestQuoteCheckoutPrice(HexFormat.of().formatHex(digest), preview);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    @Override
    @Transactional
    public void linkOrder(UUID id, UUID orderId, UUID customerId, UUID staffUserId, boolean manager) {
        RequestQuote q = loadForOrderLink(id, customerId, staffUserId, manager);
        transition(q, RequestQuoteStatus.ORDERED);
        q.setOrderId(orderId);
        publishStatusChanged(repository.save(q), false);
    }

    @Override
    @Transactional
    public void reopenForCancelledOrder(UUID orderId, boolean cancelledByCustomer) {
        repository.findByOrderId(orderId).ifPresent(q -> {
            // Not in the status transition table on purpose: only an order cancellation may reopen a quote
            q.setStatus(RequestQuoteStatus.IN_PROGRESS);
            q.setOrderId(null);
            RequestQuote saved = repository.save(q);
            // Own event, not StatusChanged: the generic IN_PROGRESS text ("staff will contact you") misleads here
            eventPublisher.publishEvent(new RequestQuoteReopenedEvent(
                    saved.getId(), saved.getCustomer().getUser().getUserId(),
                    saved.getHandledBy(), cancelledByCustomer));
        });
    }

    @Override
    @Transactional
    public RequestQuoteResponse reject(UUID id, UUID staffUserId, boolean manager, RejectRequestQuoteRequest request) {
        RequestQuote q = lockQuote(id);
        assertHandler(q, staffUserId, manager);
        transition(q, RequestQuoteStatus.REJECTED);
        if (q.getHandledBy() == null) {         // từ chối thẳng khi còn PENDING
            q.setHandledBy(staffUserId);
            q.setHandledAt(LocalDateTime.now());
        }
        q.setRejectReason(request.reason());
        RequestQuote saved = repository.save(q);
        publishStatusChanged(saved, false);
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public RequestQuoteStaffSummaryResponse getSummaryForStaff(UUID staffUserId) {
        long totalRequests = repository.count();
        long waitingClaim = repository.countByStatus(RequestQuoteStatus.PENDING);
        long handledByMe = repository.countByHandledBy(staffUserId);
        long ordered = repository.countByStatus(RequestQuoteStatus.ORDERED);
        return new RequestQuoteStaffSummaryResponse(totalRequests, waitingClaim, handledByMe, ordered);
    }

    // ===== Helpers =====

    private void publishStatusChanged(RequestQuote q, boolean byCustomer) {
        eventPublisher.publishEvent(new RequestQuoteStatusChangedEvent(
                q.getId(),
                q.getCustomer().getUser().getUserId(),
                q.getStatus(),
                q.getHandledBy(),
                q.getRejectReason(),
                byCustomer
        ));
    }

    private RequestQuote loadForOrderLink(UUID id, UUID customerId, UUID staffUserId, boolean manager) {
        RequestQuote q = lockQuote(id);
        if (!q.getCustomer().getId().equals(customerId)) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_CUSTOMER_MISMATCH);
        }
        requireOrderableQuote(q, staffUserId, manager);
        return q;
    }

    private void requireOrderableQuote(RequestQuote q, UUID staffUserId, boolean manager) {
        assertHandler(q, staffUserId, manager);
        if (!q.getStatus().canTransitionTo(RequestQuoteStatus.ORDERED)) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_INVALID_STATUS_TRANSITION);
        }
    }

    private void transition(RequestQuote q, RequestQuoteStatus next) {
        if (!q.getStatus().canTransitionTo(next)) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_INVALID_STATUS_TRANSITION);
        }
        q.setStatus(next);
    }

    // Đang IN_PROGRESS thì chỉ người đã nhận (hoặc manager) được thao tác
    private void assertHandler(RequestQuote q, UUID staffUserId, boolean manager) {
        if (q.getStatus() == RequestQuoteStatus.IN_PROGRESS
                && !manager && !staffUserId.equals(q.getHandledBy())) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_HANDLER);
        }
    }

    /** Line-level error naming the unit (and product, when it still exists) the client should fix. */
    private static AppException lineError(RequestQuoteErrorCode code, UUID productUnitId, Product product) {
        Map<String, Object> data = new HashMap<>();
        data.put("productUnitId", productUnitId);
        if (product != null) {
            data.put("productName", product.getName());
        }
        return new AppException(code, code.getMessage(), data);
    }

    private void applyItems(RequestQuote q, List<RequestQuoteItemRequest> items) {
        List<UUID> unitIds = items.stream().map(RequestQuoteItemRequest::productUnitId).toList();
        if (unitIds.size() != new HashSet<>(unitIds).size()) {
            throw new AppException(RequestQuoteErrorCode.DUPLICATE_ITEM);
        }
        Map<UUID, ProductUnit> units = loadUnits(unitIds);
        Map<UUID, Product> products = loadProducts(units);

        for (RequestQuoteItemRequest item : items) {
            ProductUnit unit = units.get(item.productUnitId());
            if (unit == null) throw lineError(RequestQuoteErrorCode.PRODUCT_UNIT_NOT_FOUND, item.productUnitId(), null);
            Product product = products.get(unit.getProductId());
            if (product == null || product.getStatus() == ProductStatus.DISCONTINUE
                    || unit.getStatus() != UnitStatus.ACTIVE || !unit.isSale()) {
                throw lineError(RequestQuoteErrorCode.PRODUCT_NOT_AVAILABLE, item.productUnitId(), product);
            }
            q.addDetail(RequestQuoteDetail.builder()
                    .productUnitId(item.productUnitId())
                    .quantity(item.quantity())
                    .build());
        }
    }

    private RequestQuoteResponse toResponse(RequestQuote q) {
        QuoteLookup lookup = lookup(q);
        RequestQuoteResponse base = mapper.toResponse(q, lookup);
        RequestQuotePricingPreview preview = q.getStatus() == RequestQuoteStatus.PENDING
                || q.getStatus() == RequestQuoteStatus.IN_PROGRESS ? pricingService.preview(q.getDetails(), lookup) : null;
        UserSummaryResponse handler = userSummaryService.getSummary(q.getHandledBy());
        Order order = q.getOrderId() == null ? null : orderRepository.findWithItemsById(q.getOrderId()).orElse(null);
        RequestQuoteOrderPricing orderPricing = order == null ? null : new RequestQuoteOrderPricing(
                order.getItems().stream().map(orderMapper::toItemResponse).toList(), order.getProductsPrice(),
                order.getShippingFee(), order.getDiscountAmount(), order.getVoucherDiscountAmount(), order.getTotal());
        return new RequestQuoteResponse(base.id(), base.customerId(), base.contactPhone(), base.contactName(),
                base.content(), base.status(), handler, base.handledAt(), base.rejectReason(), base.resultNote(),
                base.createdAt(), base.items(), q.getOrderId(), order == null ? null : order.getCode(), preview, orderPricing);
    }

    private QuoteLookup lookup(RequestQuote quote) {
        Map<UUID, ProductUnit> units = loadUnits(quote.getDetails().stream().map(RequestQuoteDetail::getProductUnitId).toList());
        return new QuoteLookup(units, loadProducts(units));
    }

    private Page<RequestQuoteSummaryResponse> toSummaryPage(Page<RequestQuote> page) {
        Map<UUID, UserSummaryResponse> handlers = userSummaryService.getSummaries(
                page.getContent().stream().map(RequestQuote::getHandledBy).filter(Objects::nonNull).distinct().toList());
        return page.map(q -> {
            RequestQuoteSummaryResponse base = mapper.toSummary(q);
            UUID handledBy = q.getHandledBy();
            UserSummaryResponse handler = handledBy == null ? null : handlers.getOrDefault(handledBy, new UserSummaryResponse(handledBy, null, null));
            return new RequestQuoteSummaryResponse(base.id(), base.customerId(), base.contactPhone(), base.contactName(),
                    base.status(), base.itemCount(), handler, base.createdAt(),
                    base.rejectReason(), base.resultNote());
        });
    }

    private Map<UUID, ProductUnit> loadUnits(List<UUID> unitIds) {
        return productUnitRepository.findAllById(unitIds).stream()
                .collect(Collectors.toMap(ProductUnit::getUnitId, Function.identity()));
    }

    private Map<UUID, Product> loadProducts(Map<UUID, ProductUnit> units) {
        List<UUID> productIds = units.values().stream().map(ProductUnit::getProductId).distinct().toList();
        return productRepository.findAllById(productIds).stream()
                .collect(Collectors.toMap(Product::getProductId, Function.identity()));
    }

    private Specification<RequestQuote> spec(UUID customerId, RequestQuoteStatus status) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (customerId != null) ps.add(cb.equal(root.get("customer").get("id"), customerId));
            if (status != null) ps.add(cb.equal(root.get("status"), status));
            return cb.and(ps.toArray(new Predicate[0]));
        };
    }

    private Customer findCustomerByUserId(UUID userId) {
        return customerRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(RequestQuoteErrorCode.CUSTOMER_NOT_FOUND));
    }

    private RequestQuote findOrThrow(UUID id) {
        return repository.findWithDetailsById(id)
                .orElseThrow(() -> new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_FOUND));
    }

    private RequestQuote lockQuote(UUID id) {
        return repository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_FOUND));
    }

    private RequestQuote findOwned(UUID userId, UUID id, boolean lock) {
        Customer customer = findCustomerByUserId(userId);
        RequestQuote q = lock ? lockQuote(id) : findOrThrow(id);
        if (!q.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_FOUND);   // không lộ sự tồn tại
        }
        return q;
    }
}
