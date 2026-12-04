package com.manhnv.capstonebakerai.quote.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.order.entity.Order;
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
        return toResponse(findOwned(userId, id));
    }

    @Override
    @Transactional
    public RequestQuoteResponse updateMine(UUID userId, UUID id, RequestQuoteRequest request) {
        RequestQuote q = findOwned(userId, id);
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
        RequestQuote q = findOwned(userId, id);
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
        RequestQuote q = findOrThrow(id);
        assertHandler(q, staffUserId, manager);
        transition(q, RequestQuoteStatus.ORDERED);
        if (request != null) q.setResultNote(request.resultNote());
        RequestQuote saved = repository.save(q);
        publishStatusChanged(saved, false);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public void assertCanLinkOrder(UUID id, UUID customerId, UUID staffUserId, boolean manager) {
        loadForOrderLink(id, customerId, staffUserId, manager);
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
        RequestQuote q = findOrThrow(id);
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
        RequestQuote q = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_FOUND));
        if (!q.getCustomer().getId().equals(customerId)) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_CUSTOMER_MISMATCH);
        }
        assertHandler(q, staffUserId, manager);
        if (!q.getStatus().canTransitionTo(RequestQuoteStatus.ORDERED)) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_INVALID_STATUS_TRANSITION);
        }
        return q;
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

    private void applyItems(RequestQuote q, List<RequestQuoteItemRequest> items) {
        List<UUID> unitIds = items.stream().map(RequestQuoteItemRequest::productUnitId).toList();
        if (unitIds.size() != new HashSet<>(unitIds).size()) {
            throw new AppException(RequestQuoteErrorCode.DUPLICATE_ITEM);
        }
        Map<UUID, ProductUnit> units = loadUnits(unitIds);
        Map<UUID, Product> products = loadProducts(units);

        for (RequestQuoteItemRequest item : items) {
            ProductUnit unit = units.get(item.productUnitId());
            if (unit == null) throw new AppException(RequestQuoteErrorCode.PRODUCT_UNIT_NOT_FOUND);
            Product product = products.get(unit.getProductId());
            if (product == null || product.getStatus() == ProductStatus.DISCONTINUE
                    || unit.getStatus() != UnitStatus.ACTIVE || !unit.isSale()) {
                throw new AppException(RequestQuoteErrorCode.PRODUCT_NOT_AVAILABLE);
            }
            q.addDetail(RequestQuoteDetail.builder()
                    .productUnitId(item.productUnitId())
                    .quantity(item.quantity())
                    .build());
        }
    }

    private RequestQuoteResponse toResponse(RequestQuote q) {
        Map<UUID, ProductUnit> units = loadUnits(
                q.getDetails().stream().map(RequestQuoteDetail::getProductUnitId).toList());
        RequestQuoteResponse base = mapper.toResponse(q, new QuoteLookup(units, loadProducts(units)));
        UserSummaryResponse handler = userSummaryService.getSummary(q.getHandledBy());
        String orderCode = q.getOrderId() == null ? null
                : orderRepository.findById(q.getOrderId()).map(Order::getCode).orElse(null);
        return new RequestQuoteResponse(base.id(), base.customerId(), base.contactPhone(), base.contactName(),
                base.content(), base.status(), handler, base.handledAt(), base.rejectReason(), base.resultNote(),
                base.createdAt(), base.items(), q.getOrderId(), orderCode);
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

    private RequestQuote findOwned(UUID userId, UUID id) {
        Customer customer = findCustomerByUserId(userId);
        RequestQuote q = findOrThrow(id);
        if (!q.getCustomer().getId().equals(customer.getId())) {
            throw new AppException(RequestQuoteErrorCode.REQUEST_QUOTE_NOT_FOUND);   // không lộ sự tồn tại
        }
        return q;
    }
}
