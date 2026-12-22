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
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SupportRequestServiceImplTest {

    @Mock SupportRequestRepository requestRepository;
    @Mock OrderRepository orderRepository;
    @Mock CustomerRepository customerRepository;
    @Mock PaymentService paymentService;
    @Mock ExpenseVoucherService expenseVoucherService;
    @Mock UserSummaryService userSummaryService;
    @Mock SupportRequestMapper mapper;
    @Mock OrderService orderService;
    @Mock Customer customer;
    @Mock SupportFileService fileService;
    @Mock
    ApplicationEventPublisher eventPublisher;
    @InjectMocks SupportRequestServiceImpl service;

    @Captor ArgumentCaptor<SupportRequest> requestCaptor;

    private static final BigDecimal TOTAL = new BigDecimal("250000");

    private final UUID userId = UUID.randomUUID();
    private final UUID managerId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();
    private final UUID itemId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        lenient().when(customer.getId()).thenReturn(customerId);
    }

    // ---------- Helper ----------

    private Order order(OrderStatus status) {
        Order order = mock(Order.class);
        lenient().when(order.getId()).thenReturn(orderId);
        lenient().when(order.getCode()).thenReturn("DH001");
        lenient().when(order.getStatus()).thenReturn(status);
        lenient().when(order.getTotal()).thenReturn(TOTAL);
        lenient().when(order.getCustomer()).thenReturn(customer);
        return order;
    }

    private void stubOrderForEvent() {
        User user = mock(User.class);
        when(user.getUserId()).thenReturn(userId);
        when(customer.getUser()).thenReturn(user);
        Order order = order(OrderStatus.CANCELLED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
    }

    /** Đơn đã giao, có 1 dòng hàng số lượng 2. */
    private Order deliveredOrder() {
        OrderItem item = mock(OrderItem.class);
        lenient().when(item.getId()).thenReturn(itemId);
        lenient().when(item.getQuantity()).thenReturn(2);
        Order order = order(OrderStatus.DELIVERED);
        lenient().when(order.getItems()).thenReturn(List.of(item));
        return order;
    }

    private void stubOwner() {
        when(customerRepository.findByUserId(userId)).thenReturn(Optional.of(customer));
    }

    private void stubOrderForUpdate(Order order) {
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        stubOwner();
    }

    private SupportRequest request(RequestType type, RequestReason reason, RequestStatus status) {
        return SupportRequest.builder()
                .orderId(orderId).customerId(customerId)
                .type(type).reason(reason).status(status)
                .refundAmount(TOTAL)
                .items(new ArrayList<>(List.of(new ComplaintItem(itemId, 1))))
                .build();
    }

    /** Yêu cầu đang được chính managerId xử lý. */
    private SupportRequest claimed(RequestType type, RequestReason reason) {
        SupportRequest entity = request(type, reason, RequestStatus.IN_PROGRESS);
        entity.setClaimedBy(managerId);
        return entity;
    }

    private void stubFindForUpdate(SupportRequest entity) {
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.of(entity));
    }

    private SupportRequestResponse stubMapper() {
        SupportRequestResponse response = mock(SupportRequestResponse.class);
        when(mapper.toResponse(any(SupportRequest.class))).thenReturn(response);
        return response;
    }

    private void stubSave() {
        when(requestRepository.save(any(SupportRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private ComplaintItemRequest itemRequest(int quantity) {
        ComplaintItemRequest item = mock(ComplaintItemRequest.class);
        lenient().when(item.orderItemId()).thenReturn(itemId);
        lenient().when(item.quantity()).thenReturn(quantity);
        return item;
    }

    private ComplaintRequest complaint(RequestReason reason, List<ComplaintItemRequest> items,
                                       List<String> evidenceUrls) {
        ComplaintRequest req = mock(ComplaintRequest.class);
        lenient().when(req.reason()).thenReturn(reason);
        lenient().when(req.items()).thenReturn(items);
        lenient().when(req.evidenceUrls()).thenReturn(evidenceUrls);
        return req;
    }

    private ComplaintRequest missingItem(int quantity) {
        ComplaintItemRequest item = itemRequest(quantity);
        return complaint(RequestReason.MISSING_ITEM, List.of(item), List.of("img.jpg"));
    }

    private void assertError(ThrowingCallable call, Object errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }

    // ---------- canRequestRefund ----------

    // UTCID01
    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"CANCELLED", "RETURNED"})
    void canRequestRefund_paidAndNoRequest_shouldReturnTrue(OrderStatus status) {
        Order order = order(status);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubOwner();
        when(paymentService.isPaid(orderId)).thenReturn(true);

        assertThat(service.canRequestRefund(userId, orderId)).isTrue();
    }

    // UTCID02
    @Test
    void canRequestRefund_wrongStatus_shouldReturnFalse() {
        Order order = order(OrderStatus.DELIVERED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubOwner();

        assertThat(service.canRequestRefund(userId, orderId)).isFalse();
        verifyNoInteractions(paymentService);
    }

    // UTCID03
    @Test
    void canRequestRefund_notPaid_shouldReturnFalse() {
        Order order = order(OrderStatus.CANCELLED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubOwner();
        when(paymentService.isPaid(orderId)).thenReturn(false);

        assertThat(service.canRequestRefund(userId, orderId)).isFalse();
    }

    // UTCID04
    @Test
    void canRequestRefund_requestExists_shouldReturnFalse() {
        Order order = order(OrderStatus.CANCELLED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubOwner();
        when(paymentService.isPaid(orderId)).thenReturn(true);
        when(requestRepository.existsByOrderIdAndTypeAndStatusNot(
                orderId, RequestType.REFUND, RequestStatus.REJECTED)).thenReturn(true);

        assertThat(service.canRequestRefund(userId, orderId)).isFalse();
    }

    // UTCID05
    @Test
    void canRequestRefund_orderNotFound_shouldThrow() {
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertError(() -> service.canRequestRefund(userId, orderId), OrderErrorCode.ORDER_NOT_FOUND);
    }

    // UTCID06
    @Test
    void canRequestRefund_customerNotFound_shouldThrow() {
        Order order = order(OrderStatus.CANCELLED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(customerRepository.findByUserId(userId)).thenReturn(Optional.empty());

        assertError(() -> service.canRequestRefund(userId, orderId), OrderErrorCode.CUSTOMER_NOT_FOUND);
    }

    // UTCID07
    @Test
    void canRequestRefund_notOwner_shouldThrowOrderNotFound() {
        Order order = order(OrderStatus.CANCELLED);
        Customer other = mock(Customer.class);
        when(other.getId()).thenReturn(UUID.randomUUID());
        when(order.getCustomer()).thenReturn(other);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubOwner();

        assertError(() -> service.canRequestRefund(userId, orderId), OrderErrorCode.ORDER_NOT_FOUND);
    }

    // ---------- createRefund ----------

    // UTCID01, UTCID02
    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"CANCELLED", "RETURNED"})
    void createRefund_refundable_shouldSavePendingRequest(OrderStatus status) {
        stubOrderForUpdate(order(status));
        when(paymentService.isPaid(orderId)).thenReturn(true);
        stubSave();
        SupportRequestResponse response = stubMapper();
        RefundRequest req = mock(RefundRequest.class);
        when(req.bankName()).thenReturn("VCB");
        when(req.accountNumber()).thenReturn("0123456789");
        when(req.accountHolder()).thenReturn("NGUYEN VAN A");

        assertThat(service.createRefund(userId, orderId, req)).isSameAs(response);

        verify(requestRepository).save(requestCaptor.capture());
        SupportRequest saved = requestCaptor.getValue();
        assertThat(saved.getType()).isEqualTo(RequestType.REFUND);
        assertThat(saved.getStatus()).isEqualTo(RequestStatus.PENDING);
        assertThat(saved.getReason()).isEqualTo(status == OrderStatus.CANCELLED
                ? RequestReason.CANCELLED_PAID : RequestReason.DELIVERY_RETURNED);
        assertThat(saved.getCustomerId()).isEqualTo(customerId);
        assertThat(saved.getBankName()).isEqualTo("VCB");
        assertThat(saved.getAccountNumber()).isEqualTo("0123456789");
        assertThat(saved.getAccountHolder()).isEqualTo("NGUYEN VAN A");
        assertThat(saved.getRefundAmount()).isEqualByComparingTo(TOTAL);
        verify(eventPublisher).publishEvent(new SupportRequestCreatedEvent(null, "DH001"));
    }

    // UTCID03
    @Test
    void createRefund_invalidStatus_shouldIncludeCurrentStatus() {
        stubOrderForUpdate(order(OrderStatus.DELIVERED));

        assertThatThrownBy(() -> service.createRefund(userId, orderId, mock(RefundRequest.class)))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(SupportErrorCode.REFUND_ORDER_STATUS_INVALID);
                    assertThat(ex.getData()).isEqualTo(Map.of("currentStatus", OrderStatus.DELIVERED));
                });
        verifyNoInteractions(paymentService, requestRepository);
    }

    @Test
    void createRefund_unpaid_shouldThrowBeforeCheckingDuplicates() {
        stubOrderForUpdate(order(OrderStatus.CANCELLED));
        when(paymentService.isPaid(orderId)).thenReturn(false);

        assertError(() -> service.createRefund(userId, orderId, mock(RefundRequest.class)),
                SupportErrorCode.REFUND_ORDER_NOT_PAID);
        verifyNoInteractions(requestRepository);
    }

    @Test
    void createRefund_existingNonRejectedRefund_shouldThrow() {
        stubOrderForUpdate(order(OrderStatus.RETURNED));
        when(paymentService.isPaid(orderId)).thenReturn(true);
        when(requestRepository.existsByOrderIdAndTypeAndStatusNot(
                orderId, RequestType.REFUND, RequestStatus.REJECTED)).thenReturn(true);

        assertError(() -> service.createRefund(userId, orderId, mock(RefundRequest.class)),
                SupportErrorCode.REFUND_ALREADY_REQUESTED);
        verify(requestRepository, never()).save(any());
    }

    // ---------- getMyRequests / getAll ----------

    // UTCID01
    @Test
    void getMyRequests_owner_shouldReturnMappedList() {
        Order order = order(OrderStatus.DELIVERED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubOwner();
        when(requestRepository.findByOrderIdOrderByCreatedAtDesc(orderId))
                .thenReturn(List.of(request(RequestType.COMPLAINT, RequestReason.MISSING_ITEM, RequestStatus.PENDING)));
        SupportRequestResponse response = stubMapper();

        assertThat(service.getMyRequests(userId, orderId)).containsExactly(response);
    }

    // UTCID01
    @Test
    void getAll_noStatus_shouldFindAll() {
        Pageable pageable = PageRequest.of(0, 10);
        when(requestRepository.findAll(pageable)).thenReturn(Page.empty(pageable));

        assertThat(service.getAll(null, pageable)).isEmpty();
        verify(requestRepository, never()).findByStatus(any(), any());
    }

    // UTCID02
    @Test
    void getAll_withStatus_shouldFindByStatusAndEnrichClaimer() {
        Pageable pageable = PageRequest.of(0, 10);
        SupportRequest entity = claimed(RequestType.REFUND, RequestReason.CANCELLED_PAID);
        when(requestRepository.findByStatus(RequestStatus.IN_PROGRESS, pageable))
                .thenReturn(new PageImpl<>(List.of(entity), pageable, 1));
        stubMapper();
        UserSummaryResponse claimer = mock(UserSummaryResponse.class);
        when(userSummaryService.getSummary(managerId)).thenReturn(claimer);

        Page<SupportRequestResponse> result = service.getAll(RequestStatus.IN_PROGRESS, pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).claimedBy()).isSameAs(claimer);
    }

    // ---------- claim ----------

    // UTCID01
    @Test
    void claim_pending_shouldMoveToInProgress() {
        SupportRequest entity = request(RequestType.REFUND, RequestReason.CANCELLED_PAID, RequestStatus.PENDING);
        stubFindForUpdate(entity);
        stubSave();
        stubMapper();

        service.claim(managerId, requestId);

        assertThat(entity.getStatus()).isEqualTo(RequestStatus.IN_PROGRESS);
        assertThat(entity.getClaimedBy()).isEqualTo(managerId);
        assertThat(entity.getClaimedAt()).isNotNull();
        verify(requestRepository).save(entity);
    }

    // UTCID02
    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"IN_PROGRESS", "COMPLETED", "REJECTED"})
    void claim_notPending_shouldThrow(RequestStatus status) {
        stubFindForUpdate(request(RequestType.REFUND, RequestReason.CANCELLED_PAID, status));

        assertRequestStatusError(() -> service.claim(managerId, requestId),
                SupportErrorCode.SUPPORT_REQUEST_NOT_PENDING, status);
        verify(requestRepository, never()).save(any());
    }

    private void assertRequestStatusError(ThrowingCallable call, SupportErrorCode code, RequestStatus status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AppException.class, ex -> {
            assertThat(ex.getErrorCode()).isEqualTo(code);
            assertThat(ex.getData()).isEqualTo(Map.of("currentStatus", status));
        });
    }

    @Test
    void claim_alreadyClaimedComplaint_shouldPreserveOwner() {
        SupportRequest entity = claimed(RequestType.COMPLAINT, RequestReason.MISSING_ITEM);
        stubFindForUpdate(entity);

        assertRequestStatusError(() -> service.claim(UUID.randomUUID(), requestId),
                SupportErrorCode.SUPPORT_REQUEST_NOT_PENDING, RequestStatus.IN_PROGRESS);
        assertThat(entity.getClaimedBy()).isEqualTo(managerId);
        verify(requestRepository, never()).save(any());
    }

    // UTCID03
    @Test
    void claim_notFound_shouldThrow() {
        when(requestRepository.findByIdForUpdate(requestId)).thenReturn(Optional.empty());

        assertError(() -> service.claim(managerId, requestId), SupportErrorCode.SUPPORT_REQUEST_NOT_FOUND);
    }

    // ---------- complete ----------

    // UTCID01
    @Test
    void complete_claimedRefund_shouldCompleteAndCreateExpense() {
        SupportRequest entity = claimed(RequestType.REFUND, RequestReason.CANCELLED_PAID);
        stubFindForUpdate(entity);
        stubSave();
        stubMapper();
        stubOrderForEvent();
        CompleteRefundRequest req = mock(CompleteRefundRequest.class);
        when(req.proofImageUrl()).thenReturn("proof.jpg");

        service.complete(managerId, requestId, req);

        assertThat(entity.getStatus()).isEqualTo(RequestStatus.COMPLETED);
        assertThat(entity.getProofImageUrl()).isEqualTo("proof.jpg");
        assertThat(entity.getResolvedAt()).isNotNull();
        verify(expenseVoucherService).createByType(
                eq(managerId), eq(ExpenseCategoryType.REFUND), eq(TOTAL), anyString());
        verify(fileService).requireOwned(managerId, "proofs", "proof.jpg");
        verify(eventPublisher).publishEvent(new SupportRequestResolvedEvent(
                userId, orderId, "DH001", RequestStatus.COMPLETED));
    }

    // UTCID02
    @Test
    void complete_notRefundType_shouldThrow() {
        stubFindForUpdate(claimed(RequestType.COMPLAINT, RequestReason.MISSING_ITEM));

        assertError(() -> service.complete(managerId, requestId, mock(CompleteRefundRequest.class)),
                SupportErrorCode.SUPPORT_REQUEST_TYPE_MISMATCH);
        verifyNoInteractions(expenseVoucherService, eventPublisher);
    }

    // UTCID03
    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"PENDING", "COMPLETED", "REJECTED"})
    void complete_notInProgress_shouldThrow(RequestStatus status) {
        stubFindForUpdate(request(RequestType.REFUND, RequestReason.CANCELLED_PAID, status));

        assertRequestStatusError(() -> service.complete(managerId, requestId, mock(CompleteRefundRequest.class)),
                SupportErrorCode.SUPPORT_REQUEST_NOT_IN_PROGRESS, status);
        verifyNoInteractions(expenseVoucherService, eventPublisher);
    }

    // UTCID04
    @Test
    void complete_claimedByOther_shouldThrow() {
        stubFindForUpdate(claimed(RequestType.REFUND, RequestReason.CANCELLED_PAID));

        assertError(() -> service.complete(UUID.randomUUID(), requestId, mock(CompleteRefundRequest.class)),
                SupportErrorCode.NOT_CLAIMED_BY_YOU);
        verifyNoInteractions(expenseVoucherService, eventPublisher);
    }

    // ---------- reject / reply ----------

    // UTCID01
    @Test
    void reject_claimed_shouldReject() {
        SupportRequest entity = claimed(RequestType.REFUND, RequestReason.CANCELLED_PAID);
        stubFindForUpdate(entity);
        stubSave();
        stubMapper();
        stubOrderForEvent();
        RejectSupportRequest req = mock(RejectSupportRequest.class);
        when(req.reason()).thenReturn("Sai thông tin");

        service.reject(managerId, requestId, req);

        assertThat(entity.getStatus()).isEqualTo(RequestStatus.REJECTED);
        assertThat(entity.getRejectReason()).isEqualTo("Sai thông tin");
        assertThat(entity.getResolvedAt()).isNotNull();
        verify(eventPublisher).publishEvent(new SupportRequestResolvedEvent(
                userId, orderId, "DH001", RequestStatus.REJECTED));
    }

    // UTCID01
    @Test
    void reply_lateDelivery_shouldComplete() {
        SupportRequest entity = claimed(RequestType.COMPLAINT, RequestReason.LATE_DELIVERY);
        stubFindForUpdate(entity);
        stubSave();
        stubMapper();
        stubOrderForEvent();
        ReplyComplaintRequest req = mock(ReplyComplaintRequest.class);
        when(req.responseText()).thenReturn("Xin lỗi bạn");

        service.reply(managerId, requestId, req);

        assertThat(entity.getResponseText()).isEqualTo("Xin lỗi bạn");
        assertThat(entity.getStatus()).isEqualTo(RequestStatus.COMPLETED);
        assertThat(entity.getResolvedAt()).isNotNull();
        verify(eventPublisher).publishEvent(new SupportRequestResolvedEvent(
                userId, orderId, "DH001", RequestStatus.COMPLETED));
    }

    // UTCID02
    @Test
    void reply_otherReason_shouldThrow() {
        stubFindForUpdate(claimed(RequestType.COMPLAINT, RequestReason.MISSING_ITEM));

        assertError(() -> service.reply(managerId, requestId, mock(ReplyComplaintRequest.class)),
                SupportErrorCode.SUPPORT_REQUEST_TYPE_MISMATCH);
        verify(requestRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    // ---------- createComplaint ----------

    // UTCID01
    @Test
    void createComplaint_validMissingItem_shouldSave() {
        stubOrderForUpdate(deliveredOrder());
        stubSave();
        SupportRequestResponse response = stubMapper();

        assertThat(service.createComplaint(userId, orderId, missingItem(2))).isSameAs(response);

        verify(requestRepository).save(requestCaptor.capture());
        SupportRequest saved = requestCaptor.getValue();
        assertThat(saved.getType()).isEqualTo(RequestType.COMPLAINT);
        assertThat(saved.getStatus()).isEqualTo(RequestStatus.PENDING);
        assertThat(saved.getItems()).hasSize(1);
        assertThat(saved.getItems().get(0).getQuantity()).isEqualTo(2);
        assertThat(saved.getEvidenceUrls()).containsExactly("img.jpg");
        verify(fileService).requireOwned(userId, "evidences", "img.jpg");
    }

    // UTCID02
    @Test
    void createComplaint_quantityOverBought_shouldThrow() {
        stubOrderForUpdate(deliveredOrder());

        assertComplaintError(missingItem(3),
                SupportErrorCode.COMPLAINT_ITEMS_INVALID, Map.of("orderItemId", itemId));
        verify(requestRepository, never()).save(any());
    }

    // UTCID03
    @Test
    void createComplaint_duplicateItem_shouldThrow() {
        stubOrderForUpdate(deliveredOrder());
        ComplaintItemRequest item = itemRequest(1);
        ComplaintRequest req = complaint(RequestReason.MISSING_ITEM, List.of(item, item), List.of("img.jpg"));

        assertComplaintError(req,
                SupportErrorCode.COMPLAINT_ITEMS_INVALID, Map.of("orderItemId", itemId));
        verify(requestRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void createComplaint_noEvidence_shouldThrow() {
        stubOrderForUpdate(deliveredOrder());
        ComplaintItemRequest item = itemRequest(1);
        ComplaintRequest req = complaint(RequestReason.MISSING_ITEM, List.of(item), List.of());

        assertError(() -> service.createComplaint(userId, orderId, req),
                SupportErrorCode.COMPLAINT_EVIDENCE_REQUIRED);
    }

    // UTCID05
    @Test
    void createComplaint_noItems_shouldThrow() {
        stubOrderForUpdate(deliveredOrder());
        ComplaintRequest req = complaint(RequestReason.MISSING_ITEM, List.of(), List.of("img.jpg"));

        assertError(() -> service.createComplaint(userId, orderId, req),
                SupportErrorCode.COMPLAINT_ITEMS_REQUIRED);
    }

    // UTCID06
    @Test
    void createComplaint_replacementOrder_shouldThrow() {
        Order order = deliveredOrder();
        when(order.isReplacement()).thenReturn(true);
        stubOrderForUpdate(order);

        assertError(() -> service.createComplaint(userId, orderId, missingItem(1)),
                SupportErrorCode.COMPLAINT_REPLACEMENT_NOT_ALLOWED);
    }

    // UTCID07
    @Test
    void createComplaint_missingItemNotDelivered_shouldThrow() {
        stubOrderForUpdate(order(OrderStatus.SHIPPING));

        assertComplaintError(missingItem(1),
                SupportErrorCode.COMPLAINT_ORDER_STATUS_INVALID, Map.of("currentStatus", OrderStatus.SHIPPING));
    }

    // UTCID08
    @Test
    void createComplaint_missingItemAlreadyRequested_shouldThrow() {
        stubOrderForUpdate(deliveredOrder());
        when(requestRepository.existsByOrderIdAndReasonAndStatusNot(
                orderId, RequestReason.MISSING_ITEM, RequestStatus.REJECTED)).thenReturn(true);

        assertComplaintError(missingItem(1),
                SupportErrorCode.COMPLAINT_ALREADY_EXISTS, null);
    }

    // UTCID09
    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PENDING", "CONFIRMED", "READY_TO_SHIP", "SHIPPING"})
    void createComplaint_lateDelivery_shouldSave(OrderStatus status) {
        stubOrderForUpdate(order(status));
        stubSave();
        stubMapper();

        service.createComplaint(userId, orderId, complaint(RequestReason.LATE_DELIVERY, null, null));

        verify(requestRepository).save(requestCaptor.capture());
        assertThat(requestCaptor.getValue().getReason()).isEqualTo(RequestReason.LATE_DELIVERY);
        assertThat(requestCaptor.getValue().getItems()).isEmpty();
        assertThat(requestCaptor.getValue().getEvidenceUrls()).isEmpty();
    }

    // UTCID10
    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"DELIVERED", "CANCELLED", "RETURNED"})
    void createComplaint_lateDeliveryWrongStatus_shouldThrow(OrderStatus status) {
        stubOrderForUpdate(order(status));

        assertComplaintError(complaint(RequestReason.LATE_DELIVERY, null, null),
                SupportErrorCode.COMPLAINT_ORDER_STATUS_INVALID, Map.of("currentStatus", status));
    }

    // UTCID11
    @Test
    void createComplaint_lateDeliveryAlreadyOpen_shouldThrow() {
        stubOrderForUpdate(order(OrderStatus.SHIPPING));
        when(requestRepository.existsByOrderIdAndReasonAndStatusIn(orderId, RequestReason.LATE_DELIVERY,
                List.of(RequestStatus.PENDING, RequestStatus.IN_PROGRESS))).thenReturn(true);

        assertComplaintError(complaint(RequestReason.LATE_DELIVERY, null, null),
                SupportErrorCode.COMPLAINT_ALREADY_EXISTS, null);
    }

    // UTCID12
    @Test
    void createComplaint_unsupportedReason_shouldThrow() {
        stubOrderForUpdate(order(OrderStatus.DELIVERED));

        assertError(() -> service.createComplaint(userId, orderId, complaint(RequestReason.CANCELLED_PAID, null, null)),
                SupportErrorCode.COMPLAINT_REASON_INVALID);
    }

    private void assertComplaintError(ComplaintRequest req, SupportErrorCode code, Map<String, ?> data) {
        assertThatThrownBy(() -> service.createComplaint(userId, orderId, req))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(code);
                    assertThat(ex.getData()).isEqualTo(data);
                });
    }

    @Test
    void createComplaint_unknownItem_shouldIdentifyOffendingItem() {
        stubOrderForUpdate(deliveredOrder());
        UUID otherId = UUID.randomUUID();
        ComplaintItemRequest other = itemRequest(1);
        when(other.orderItemId()).thenReturn(otherId);
        ComplaintRequest req = complaint(RequestReason.MISSING_ITEM,
                List.of(itemRequest(1), other), List.of("img.jpg"));

        assertComplaintError(req, SupportErrorCode.COMPLAINT_ITEMS_INVALID, Map.of("orderItemId", otherId));
        verify(requestRepository, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = RequestReason.class, names = {"MISSING_ITEM", "LATE_DELIVERY"})
    void createComplaint_invalidStatus_shouldPrecedeFormAndDuplicateChecks(RequestReason reason) {
        stubOrderForUpdate(order(OrderStatus.CANCELLED));

        assertComplaintError(complaint(reason, null, null), SupportErrorCode.COMPLAINT_ORDER_STATUS_INVALID,
                Map.of("currentStatus", OrderStatus.CANCELLED));
        verifyNoInteractions(requestRepository);
    }

    @Test
    void createComplaint_duplicateMissingItem_shouldPrecedeQuantityCheck() {
        stubOrderForUpdate(deliveredOrder());
        when(requestRepository.existsByOrderIdAndReasonAndStatusNot(
                orderId, RequestReason.MISSING_ITEM, RequestStatus.REJECTED)).thenReturn(true);

        assertComplaintError(missingItem(3), SupportErrorCode.COMPLAINT_ALREADY_EXISTS, null);
        verify(requestRepository, never()).save(any());
    }

    // ---------- Replacement ----------

    // UTCID13
    @Test
    void getReplacementRates_missingItem_shouldReturnRates() {
        SupportRequest entity = request(RequestType.COMPLAINT, RequestReason.MISSING_ITEM, RequestStatus.PENDING);
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(entity));
        List<ShippingRateResponse> rates = List.of(mock(ShippingRateResponse.class));
        when(orderService.previewReplacementRates(orderId, Map.of(itemId, 1))).thenReturn(rates);

        assertThat(service.getReplacementRates(requestId)).isEqualTo(rates);
    }

    // UTCID14
    @Test
    void getReplacementRates_otherReason_shouldThrow() {
        SupportRequest entity = request(RequestType.COMPLAINT, RequestReason.LATE_DELIVERY, RequestStatus.PENDING);
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(entity));

        assertError(() -> service.getReplacementRates(requestId), SupportErrorCode.SUPPORT_REQUEST_TYPE_MISMATCH);
        verifyNoInteractions(orderService);
    }

    @Test
    void createReplacement_lateDelivery_shouldRejectWrongType() {
        stubFindForUpdate(claimed(RequestType.COMPLAINT, RequestReason.LATE_DELIVERY));

        assertError(() -> service.createReplacement(managerId, requestId, mock(CreateReplacementRequest.class)),
                SupportErrorCode.SUPPORT_REQUEST_TYPE_MISMATCH);
        verifyNoInteractions(orderService);
    }

    // UTCID15
    @Test
    void createReplacement_packingMissing_shouldPassFalse() {
        verifyReplacement(ReplacementCause.PACKING_MISSING, false);
    }

    // UTCID16
    @Test
    void createReplacement_otherCause_shouldPassTrue() {
        ReplacementCause other = Arrays.stream(ReplacementCause.values())
                .filter(c -> c != ReplacementCause.PACKING_MISSING)
                .findFirst().orElseThrow();
        verifyReplacement(other, true);
    }

    private void verifyReplacement(ReplacementCause cause, boolean expectedFlag) {
        SupportRequest entity = claimed(RequestType.COMPLAINT, RequestReason.MISSING_ITEM);
        stubFindForUpdate(entity);
        stubSave();
        stubMapper();
        CreateReplacementRequest req = mock(CreateReplacementRequest.class);
        when(req.cause()).thenReturn(cause);
        var rateId = req.rateId();
        UUID newOrderId = UUID.randomUUID();
        when(orderService.createReplacement(orderId, Map.of(itemId, 1), expectedFlag, rateId, managerId))
                .thenReturn(newOrderId);

        service.createReplacement(managerId, requestId, req);

        assertThat(entity.getCause()).isEqualTo(cause);
        assertThat(entity.getReplacementOrderId()).isEqualTo(newOrderId);
        assertThat(entity.getStatus()).isEqualTo(RequestStatus.COMPLETED);
    }

    // UTCID17
    @Test
    void complete_invalidProofUrl_shouldThrow() {
        SupportRequest entity = claimed(RequestType.REFUND, RequestReason.CANCELLED_PAID);
        stubFindForUpdate(entity);
        CompleteRefundRequest req = mock(CompleteRefundRequest.class);
        when(req.proofImageUrl()).thenReturn("proof.jpg");
        doThrow(new AppException(SupportErrorCode.INVALID_FILE_URL))
                .when(fileService).requireOwned(managerId, "proofs", "proof.jpg");

        assertError(() -> service.complete(managerId, requestId, req),
                SupportErrorCode.INVALID_FILE_URL);
        assertThat(entity.getStatus()).isEqualTo(RequestStatus.IN_PROGRESS);
        verify(requestRepository, never()).save(any());
        verifyNoInteractions(expenseVoucherService);
    }

    // UTCID18
    @Test
    void createComplaint_invalidEvidenceUrl_shouldThrow() {
        stubOrderForUpdate(deliveredOrder());
        doThrow(new AppException(SupportErrorCode.INVALID_FILE_URL))
                .when(fileService).requireOwned(userId, "evidences", "img.jpg");

        assertError(() -> service.createComplaint(userId, orderId, missingItem(1)),
                SupportErrorCode.INVALID_FILE_URL);
        verify(requestRepository, never()).save(any());
    }

    // Get by id
    @Test
    void getById_found_shouldReturnOrderCode() {
        when(requestRepository.findById(requestId)).thenReturn(Optional.of(
                request(RequestType.REFUND, RequestReason.CANCELLED_PAID, RequestStatus.PENDING)));
        Order order = order(OrderStatus.CANCELLED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        stubMapper();

        User user = mock(User.class);
        when(user.getFullName()).thenReturn("Nguyen Van A");
        when(customer.getUser()).thenReturn(user);   // dòng đang thiếu

        SupportRequestResponse result = service.getById(requestId);

        assertThat(result.orderCode()).isEqualTo("DH001");
        assertThat(result.customerName()).isEqualTo("Nguyen Van A");
    }

    @Test
    void getById_notFound_shouldThrow() {
        when(requestRepository.findById(requestId)).thenReturn(Optional.empty());

        assertError(() -> service.getById(requestId), SupportErrorCode.SUPPORT_REQUEST_NOT_FOUND);
    }
}
