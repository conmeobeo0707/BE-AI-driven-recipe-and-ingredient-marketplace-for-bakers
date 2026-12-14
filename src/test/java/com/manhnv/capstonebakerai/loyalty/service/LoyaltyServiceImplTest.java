package com.manhnv.capstonebakerai.loyalty.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.loyalty.config.LoyaltyProperties;
import com.manhnv.capstonebakerai.loyalty.entity.AiUsage;
import com.manhnv.capstonebakerai.loyalty.entity.LoyaltyTransaction;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.loyalty.enums.AiUsageStatus;
import com.manhnv.capstonebakerai.loyalty.enums.LoyaltyTransactionType;
import com.manhnv.capstonebakerai.loyalty.exception.LoyaltyErrorCode;
import com.manhnv.capstonebakerai.loyalty.repository.AiUsageRepository;
import com.manhnv.capstonebakerai.loyalty.repository.LoyaltyTransactionRepository;
import com.manhnv.capstonebakerai.loyalty.repository.LoyaltyWalletRepository;
import com.manhnv.capstonebakerai.order.entity.Order;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.repository.OrderRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for LoyaltyServiceImpl.
 * Prices come from the real LoyaltyProperties defaults (same as application.properties): image 2, video 5.
 * UTCID numbers match sheets "ChargeForAi", "RefundAiError", "PriceOfAiFeature", "HandleOrderDelivered",
 * "ExpectedOrderPoints", "GrantWelcomePoints", "GetLoyaltyBalance" and "GetLoyaltyTransactions" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class LoyaltyServiceImplTest {

    @Mock LoyaltyWalletRepository walletRepository;
    @Mock LoyaltyTransactionRepository transactionRepository;
    @Mock AiUsageRepository aiUsageRepository;
    @Mock OrderRepository orderRepository;
    @Mock EntityManager entityManager;

    private final LoyaltyProperties properties = new LoyaltyProperties();
    private LoyaltyServiceImpl loyaltyService;

    private final UUID customerId = UUID.randomUUID();
    private final UUID usageId = UUID.randomUUID();
    private Customer customer;

    @BeforeEach
    void setUp() {
        loyaltyService = new LoyaltyServiceImpl(walletRepository, transactionRepository, aiUsageRepository,
                orderRepository, properties, entityManager);
        customer = new Customer();
        customer.setId(customerId);
    }

    // ---------- helpers ----------

    private void givenCustomerReference() {
        when(entityManager.getReference(Customer.class, customerId)).thenReturn(customer);
    }

    private void givenUsageSavedWithId() {
        when(aiUsageRepository.saveAndFlush(any(AiUsage.class))).thenAnswer(invocation -> {
            AiUsage usage = invocation.getArgument(0);
            usage.setId(usageId);
            return usage;
        });
    }

    private void givenUsageReference() {
        AiUsage reference = new AiUsage();
        reference.setId(usageId);
        when(entityManager.getReference(AiUsage.class, usageId)).thenReturn(reference);
    }

    private AiUsage savedUsage() {
        ArgumentCaptor<AiUsage> captor = ArgumentCaptor.forClass(AiUsage.class);
        verify(aiUsageRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private LoyaltyTransaction savedTransaction() {
        ArgumentCaptor<LoyaltyTransaction> captor = ArgumentCaptor.forClass(LoyaltyTransaction.class);
        verify(transactionRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private AiUsage chargedUsage(int points) {
        AiUsage usage = new AiUsage();
        usage.setId(usageId);
        usage.setCustomer(customer);
        usage.setFeature(AiFeature.RECIPE_VIDEO);
        usage.setPointsCharged(points);
        return usage;
    }

    // ================= chargeForAi =================
    @Nested
    class ChargeForAi {

        // UTCID01
        @Test
        void chargeForAi_imageWithEnoughPoints_shouldDebitAndRecordSpend() {
            when(walletRepository.debit(customerId, 2)).thenReturn(1);
            when(walletRepository.findBalance(customerId)).thenReturn(Optional.of(8));
            givenCustomerReference();
            givenUsageSavedWithId();
            givenUsageReference();

            UUID result = loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE);

            assertThat(result).isEqualTo(usageId);
            AiUsage usage = savedUsage();
            assertThat(usage.getCustomer()).isSameAs(customer);
            assertThat(usage.getFeature()).isEqualTo(AiFeature.INGREDIENT_IMAGE);
            assertThat(usage.getPointsCharged()).isEqualTo(2);
            LoyaltyTransaction transaction = savedTransaction();
            assertThat(transaction.getType()).isEqualTo(LoyaltyTransactionType.AI_SPEND);
            assertThat(transaction.getPoints()).isEqualTo(-2);
            assertThat(transaction.getBalanceAfter()).isEqualTo(8);
            assertThat(transaction.getAiUsage().getId()).isEqualTo(usageId);
            assertThat(transaction.getOrder()).isNull();
            assertThat(transaction.getNote()).isEqualTo("Nhận diện nguyên liệu bằng ảnh");
        }

        // UTCID02
        @Test
        void chargeForAi_recipeVideo_shouldDebitFivePointsWithVideoNote() {
            when(walletRepository.debit(customerId, 5)).thenReturn(1);
            when(walletRepository.findBalance(customerId)).thenReturn(Optional.of(15));
            givenCustomerReference();
            givenUsageSavedWithId();
            givenUsageReference();

            loyaltyService.chargeForAi(customerId, AiFeature.RECIPE_VIDEO);

            assertThat(savedUsage().getPointsCharged()).isEqualTo(5);
            LoyaltyTransaction transaction = savedTransaction();
            assertThat(transaction.getPoints()).isEqualTo(-5);
            assertThat(transaction.getNote()).isEqualTo("Tóm tắt công thức từ video");
        }

        // UTCID03
        @Test
        void chargeForAi_notEnoughPoints_shouldThrowAndRecordNothing() {
            when(walletRepository.debit(customerId, 2)).thenReturn(0);

            assertThatThrownBy(() -> loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE))
                    .isInstanceOf(AppException.class)
                    .hasMessage("You need 2 points to use this feature")
                    .extracting(exception -> ((AppException) exception).getErrorCode())
                    .isEqualTo(LoyaltyErrorCode.INSUFFICIENT_POINTS);
            verifyNoInteractions(aiUsageRepository, transactionRepository);
        }

        // UTCID04
        @Test
        void chargeForAi_freeFeature_shouldRecordUsageWithoutDebitOrTransaction() {
            properties.setIngredientImagePrice(0);
            givenCustomerReference();
            givenUsageSavedWithId();

            UUID result = loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE);

            assertThat(result).isEqualTo(usageId);
            assertThat(savedUsage().getPointsCharged()).isZero();
            verify(walletRepository, never()).debit(any(), anyInt());
            verifyNoInteractions(transactionRepository);
        }

        // UTCID05
        @Test
        void chargeForAi_negativePriceConfig_shouldBeTreatedAsFree() {
            properties.setIngredientImagePrice(-3);
            givenCustomerReference();
            givenUsageSavedWithId();

            loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE);

            assertThat(savedUsage().getPointsCharged()).isZero();
            verify(walletRepository, never()).debit(any(), anyInt());
            verifyNoInteractions(transactionRepository);
        }
    }

    // ================= refundAiError =================
    @Nested
    class RefundAiError {

        // UTCID01
        @Test
        void refundAiError_chargedUsage_shouldCreditPointsAndRecordRefund() {
            when(aiUsageRepository.findById(usageId)).thenReturn(Optional.of(chargedUsage(5)));
            when(aiUsageRepository.markRefundedByError(usageId)).thenReturn(1);
            when(walletRepository.findBalance(customerId)).thenReturn(Optional.of(20));
            givenCustomerReference();
            givenUsageReference();

            boolean refunded = loyaltyService.refundAiError(usageId, "AI gặp lỗi");

            assertThat(refunded).isTrue();
            verify(walletRepository).createIfMissing(customerId);
            verify(walletRepository).credit(customerId, 5);
            LoyaltyTransaction transaction = savedTransaction();
            assertThat(transaction.getType()).isEqualTo(LoyaltyTransactionType.AI_REFUND_ERROR);
            assertThat(transaction.getPoints()).isEqualTo(5);
            assertThat(transaction.getBalanceAfter()).isEqualTo(20);
            assertThat(transaction.getAiUsage().getId()).isEqualTo(usageId);
            assertThat(transaction.getNote()).isEqualTo("Hoàn điểm: AI gặp lỗi");
        }

        // UTCID02
        @Test
        void refundAiError_alreadyRefunded_shouldReturnFalseWithoutCredit() {
            when(aiUsageRepository.findById(usageId)).thenReturn(Optional.of(chargedUsage(5)));
            when(aiUsageRepository.markRefundedByError(usageId)).thenReturn(0);

            assertThat(loyaltyService.refundAiError(usageId, "AI gặp lỗi")).isFalse();
            verify(walletRepository, never()).credit(any(), anyInt());
            verifyNoInteractions(transactionRepository);
        }

        // UTCID03
        @Test
        void refundAiError_freeUsage_shouldMarkRefundedWithoutTransaction() {
            when(aiUsageRepository.findById(usageId)).thenReturn(Optional.of(chargedUsage(0)));
            when(aiUsageRepository.markRefundedByError(usageId)).thenReturn(1);

            assertThat(loyaltyService.refundAiError(usageId, "AI gặp lỗi")).isTrue();
            verify(walletRepository, never()).credit(any(), anyInt());
            verifyNoInteractions(transactionRepository);
        }

        // UTCID04
        @Test
        void refundAiError_unknownUsage_shouldThrowUsageNotFound() {
            when(aiUsageRepository.findById(usageId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> loyaltyService.refundAiError(usageId, "AI gặp lỗi"))
                    .isInstanceOf(AppException.class)
                    .extracting(exception -> ((AppException) exception).getErrorCode())
                    .isEqualTo(LoyaltyErrorCode.AI_USAGE_NOT_FOUND);
            verify(aiUsageRepository, never()).markRefundedByError(any());
            verifyNoInteractions(walletRepository, transactionRepository);
        }
    }

    // ================= priceOf =================
    @Nested
    class PriceOf {

        // UTCID01
        @Test
        void priceOf_ingredientImage_shouldReturnConfiguredPrice() {
            assertThat(loyaltyService.priceOf(AiFeature.INGREDIENT_IMAGE)).isEqualTo(2);
        }

        // UTCID02
        @Test
        void priceOf_recipeVideo_shouldReturnConfiguredPrice() {
            assertThat(loyaltyService.priceOf(AiFeature.RECIPE_VIDEO)).isEqualTo(5);
        }
    }

    // ---------- helpers for order points ----------

    private final UUID orderId = UUID.randomUUID();
    private final LocalDateTime placedAt = LocalDateTime.now().minusHours(2);

    /** Orders that keep the first-order bonus: everything except CANCELLED and RETURNED. */
    private static final Set<OrderStatus> GOING_OR_DELIVERED = Set.of(OrderStatus.AWAITING_PAYMENT,
            OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.READY_TO_SHIP, OrderStatus.SHIPPING,
            OrderStatus.DELIVERED);

    private Order order(OrderStatus status, String revenue) {
        Order order = new Order();
        order.setId(orderId);
        order.setCode("ORD-001");
        order.setCustomer(customer);
        order.setStatus(status);
        order.setRevenue(revenue == null ? null : new BigDecimal(revenue));
        order.setCreatedAt(placedAt);
        return order;
    }

    private void givenOrder(Order order) {
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
    }

    /** Preview before ordering: first order = the customer has no other order going or delivered. */
    private void givenNoOrderGoingOrDelivered(boolean firstOrder) {
        when(orderRepository.existsByCustomer_IdAndStatusIn(customerId, GOING_OR_DELIVERED)).thenReturn(!firstOrder);
    }

    /** First order = no order going or delivered was placed before this one. */
    private void givenFirstOrder(boolean firstOrder) {
        when(orderRepository.existsOrderPlacedBefore(customerId, orderId, placedAt, GOING_OR_DELIVERED))
                .thenReturn(!firstOrder);
    }

    /** References and balance read while an ORDER_EARN transaction is recorded. */
    private void givenCreditRecorded() {
        givenCustomerReference();
        Order reference = new Order();
        reference.setId(orderId);
        when(entityManager.getReference(Order.class, orderId)).thenReturn(reference);
        when(walletRepository.findBalance(customerId)).thenReturn(Optional.of(100));
    }

    private void assertEarned(int points) {
        verify(walletRepository).createIfMissing(customerId);
        verify(walletRepository).credit(customerId, points);
        LoyaltyTransaction transaction = savedTransaction();
        assertThat(transaction.getType()).isEqualTo(LoyaltyTransactionType.ORDER_EARN);
        assertThat(transaction.getPoints()).isEqualTo(points);
        assertThat(transaction.getOrder().getId()).isEqualTo(orderId);
        assertThat(transaction.getAiUsage()).isNull();
    }

    private void assertNothingEarned() {
        verify(walletRepository, never()).credit(any(), anyInt());
        verify(transactionRepository, never()).saveAndFlush(any());
    }

    // ================= handleOrderDelivered: order points =================
    @Nested
    class EarnOrderPoints {

        // UTCID01
        @Test
        void handleOrderDelivered_regularOrder_shouldEarnOnePointPer10000() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenFirstOrder(false);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(25);
            assertThat(savedTransaction().getNote()).isEqualTo("Tích điểm đơn ORD-001");
        }

        // UTCID02
        @Test
        void handleOrderDelivered_firstOrder_shouldEarnDoublePoints() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenFirstOrder(true);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(50);
            assertThat(savedTransaction().getNote()).isEqualTo("Tích điểm đơn ORD-001 (nhân đôi đơn đầu tiên)");
        }

        // UTCID03
        @Test
        void handleOrderDelivered_revenue19999_shouldRoundDownToOnePoint() {
            givenOrder(order(OrderStatus.DELIVERED, "19999"));
            givenFirstOrder(false);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(1);
        }

        // UTCID04
        @Test
        void handleOrderDelivered_revenue9999_shouldEarnNothing() {
            givenOrder(order(OrderStatus.DELIVERED, "9999"));
            givenFirstOrder(false);

            loyaltyService.handleOrderDelivered(orderId);

            assertNothingEarned();
        }

        // UTCID05
        @Test
        void handleOrderDelivered_revenueAboveCap_shouldBeCappedAt500() {
            givenOrder(order(OrderStatus.DELIVERED, "5010000"));
            givenFirstOrder(false);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(500);
        }

        // UTCID06
        @Test
        void handleOrderDelivered_doubledFirstOrderAboveCap_shouldBeCappedAt500() {
            givenOrder(order(OrderStatus.DELIVERED, "2600000"));
            givenFirstOrder(true);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(500);
        }

        // UTCID07
        @Test
        void handleOrderDelivered_unknownOrder_shouldDoNothing() {
            when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

            loyaltyService.handleOrderDelivered(orderId);

            verifyNoInteractions(walletRepository, transactionRepository, aiUsageRepository);
        }

        // UTCID08
        @Test
        void handleOrderDelivered_orderNotDelivered_shouldDoNothing() {
            givenOrder(order(OrderStatus.SHIPPING, "250000"));

            loyaltyService.handleOrderDelivered(orderId);

            verifyNoInteractions(walletRepository, transactionRepository, aiUsageRepository);
        }

        // UTCID09
        @Test
        void handleOrderDelivered_pointsAlreadyEarnedForOrder_shouldNotEarnAgain() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            when(transactionRepository.existsByOrder_IdAndType(orderId, LoyaltyTransactionType.ORDER_EARN)).thenReturn(true);

            loyaltyService.handleOrderDelivered(orderId);

            assertNothingEarned();
        }

        // UTCID10
        @Test
        void handleOrderDelivered_revenueNull_shouldEarnNothing() {
            givenOrder(order(OrderStatus.DELIVERED, null));
            givenFirstOrder(false);

            loyaltyService.handleOrderDelivered(orderId);

            assertNothingEarned();
        }

        // UTCID11
        // DF-LOY-01 (fixed)
        @Test
        void handleOrderDelivered_secondOrderAfterZeroPointFirstOrder_shouldNotBeDoubled() {
            // The customer's earlier delivered order had revenue 5,000 VND and earned 0 points (no ORDER_EARN row),
            // but it is still a delivered order, so this one is not the first.
            givenOrder(order(OrderStatus.DELIVERED, "90000"));
            givenFirstOrder(false);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(9);
        }

        // UTCID20-22 continue after RefundAiOnPurchase (UTCID12-19): two orders on their way at the same time.

        // UTCID20
        @Test
        void handleOrderDelivered_deliveredBeforeAnEarlierOrderStillShipping_shouldEarnNormalPoints() {
            // Customer placed order A (still SHIPPING), then this order B, which is delivered first:
            // the bonus stays with A, so B is not doubled although no other order is delivered yet.
            givenOrder(order(OrderStatus.DELIVERED, "300000"));
            givenFirstOrder(false);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(30);
            assertThat(savedTransaction().getNote()).isEqualTo("Tích điểm đơn ORD-001");
        }

        // UTCID21
        @Test
        void handleOrderDelivered_earliestOrderDeliveredAfterALaterOne_shouldStillBeDoubled() {
            // This order A was placed first; a later order B is already delivered (with normal points).
            // B was placed after A, so it does not take the bonus: A earns double.
            givenOrder(order(OrderStatus.DELIVERED, "500000"));
            givenFirstOrder(true);
            givenCreditRecorded();

            loyaltyService.handleOrderDelivered(orderId);

            assertEarned(100);
            assertThat(savedTransaction().getNote()).isEqualTo("Tích điểm đơn ORD-001 (nhân đôi đơn đầu tiên)");
        }

        // UTCID22
        @Test
        void handleOrderDelivered_orderWithoutCreationTime_shouldCompareFromNow() {
            Order order = order(OrderStatus.DELIVERED, "90000");
            order.setCreatedAt(null);
            givenOrder(order);
            ArgumentCaptor<LocalDateTime> compared = ArgumentCaptor.forClass(LocalDateTime.class);
            when(orderRepository.existsOrderPlacedBefore(eq(customerId), eq(orderId), compared.capture(),
                    eq(GOING_OR_DELIVERED))).thenReturn(false);
            givenCreditRecorded();
            LocalDateTime before = LocalDateTime.now();

            loyaltyService.handleOrderDelivered(orderId);

            assertThat(compared.getValue()).isBetween(before, LocalDateTime.now());
            assertEarned(18);
        }
    }

    // ================= handleOrderDelivered: AI refund on purchase =================
    // Continues the UTCID numbering of sheet "HandleOrderDelivered" (UTCID01-11 are in EarnOrderPoints).
    @Nested
    class RefundAiOnPurchase {

        /** Earning is skipped so only the refund branch runs. */
        private void givenPointsAlreadyEarned() {
            when(transactionRepository.existsByOrder_IdAndType(orderId, LoyaltyTransactionType.ORDER_EARN)).thenReturn(true);
        }

        private void givenLatestChargedUsage(AiUsage usage) {
            when(aiUsageRepository.findFirstByCustomer_IdAndStatusAndUsedAtBetweenOrderByPointsChargedDescUsedAtDesc(
                    eq(customerId), eq(AiUsageStatus.CHARGED), any(Instant.class), any(Instant.class)))
                    .thenReturn(Optional.ofNullable(usage));
        }

        private void givenOrderReference() {
            Order reference = new Order();
            reference.setId(orderId);
            when(entityManager.getReference(Order.class, orderId)).thenReturn(reference);
        }

        private void assertNoRefund() {
            verify(walletRepository, never()).credit(any(), anyInt());
            verify(transactionRepository, never()).saveAndFlush(any());
        }

        // UTCID12
        @Test
        void handleOrderDelivered_orderOver100kWithRecentAiUse_shouldRefundThatUse() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenPointsAlreadyEarned();
            givenLatestChargedUsage(chargedUsage(5));
            when(aiUsageRepository.markRefundedByPurchase(eq(usageId), any(Order.class))).thenReturn(1);
            givenCreditRecorded();
            givenUsageReference();

            loyaltyService.handleOrderDelivered(orderId);

            verify(walletRepository).credit(customerId, 5);
            LoyaltyTransaction transaction = savedTransaction();
            assertThat(transaction.getType()).isEqualTo(LoyaltyTransactionType.AI_REFUND_PURCHASE);
            assertThat(transaction.getPoints()).isEqualTo(5);
            assertThat(transaction.getOrder().getId()).isEqualTo(orderId);
            assertThat(transaction.getAiUsage().getId()).isEqualTo(usageId);
            assertThat(transaction.getNote()).isEqualTo("Hoàn điểm AI khi mua đơn ORD-001");
        }

        // UTCID13
        @Test
        void handleOrderDelivered_revenueExactly100k_shouldRefund() {
            givenOrder(order(OrderStatus.DELIVERED, "100000"));
            givenPointsAlreadyEarned();
            givenLatestChargedUsage(chargedUsage(2));
            when(aiUsageRepository.markRefundedByPurchase(eq(usageId), any(Order.class))).thenReturn(1);
            givenCreditRecorded();
            givenUsageReference();

            loyaltyService.handleOrderDelivered(orderId);

            verify(walletRepository).credit(customerId, 2);
        }

        // UTCID14
        @Test
        void handleOrderDelivered_revenue99999_shouldNotLookForAiUse() {
            givenOrder(order(OrderStatus.DELIVERED, "99999"));
            givenPointsAlreadyEarned();

            loyaltyService.handleOrderDelivered(orderId);

            verifyNoInteractions(aiUsageRepository);
            assertNoRefund();
        }

        // UTCID15
        @Test
        void handleOrderDelivered_noAiUseInLast7Days_shouldNotRefund() {
            Order delivered = order(OrderStatus.DELIVERED, "250000");
            givenOrder(delivered);
            givenPointsAlreadyEarned();
            givenLatestChargedUsage(null);

            loyaltyService.handleOrderDelivered(orderId);

            ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
            ArgumentCaptor<Instant> to = ArgumentCaptor.forClass(Instant.class);
            verify(aiUsageRepository).findFirstByCustomer_IdAndStatusAndUsedAtBetweenOrderByPointsChargedDescUsedAtDesc(
                    eq(customerId), eq(AiUsageStatus.CHARGED), from.capture(), to.capture());
            Instant placedAt = delivered.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant();
            assertThat(to.getValue()).isEqualTo(placedAt);
            assertThat(Duration.between(from.getValue(), to.getValue())).isEqualTo(Duration.ofDays(7));
            verify(aiUsageRepository, never()).markRefundedByPurchase(any(), any());
            assertNoRefund();
        }

        // UTCID16
        @Test
        void handleOrderDelivered_orderAlreadyGaveAiRefund_shouldNotRefundAgain() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenPointsAlreadyEarned();
            when(transactionRepository.existsByOrder_IdAndType(orderId, LoyaltyTransactionType.AI_REFUND_PURCHASE))
                    .thenReturn(true);

            loyaltyService.handleOrderDelivered(orderId);

            verifyNoInteractions(aiUsageRepository);
            assertNoRefund();
        }

        // UTCID17
        @Test
        void handleOrderDelivered_aiUseRefundedConcurrently_shouldNotCredit() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenPointsAlreadyEarned();
            givenLatestChargedUsage(chargedUsage(5));
            givenOrderReference();
            when(aiUsageRepository.markRefundedByPurchase(eq(usageId), any(Order.class))).thenReturn(0);

            loyaltyService.handleOrderDelivered(orderId);

            assertNoRefund();
        }

        // UTCID18
        @Test
        void handleOrderDelivered_freeAiUse_shouldBeMarkedWithoutCredit() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenPointsAlreadyEarned();
            givenLatestChargedUsage(chargedUsage(0));
            givenOrderReference();
            when(aiUsageRepository.markRefundedByPurchase(eq(usageId), any(Order.class))).thenReturn(1);

            loyaltyService.handleOrderDelivered(orderId);

            verify(aiUsageRepository).markRefundedByPurchase(eq(usageId), any(Order.class));
            assertNoRefund();
        }

        // UTCID19
        @Test
        void handleOrderDelivered_regularOrderWithRecentAiUse_shouldEarnPointsThenRefund() {
            givenOrder(order(OrderStatus.DELIVERED, "250000"));
            givenFirstOrder(false);
            givenLatestChargedUsage(chargedUsage(5));
            when(aiUsageRepository.markRefundedByPurchase(eq(usageId), any(Order.class))).thenReturn(1);
            givenCreditRecorded();
            givenUsageReference();

            loyaltyService.handleOrderDelivered(orderId);

            ArgumentCaptor<LoyaltyTransaction> transactions = ArgumentCaptor.forClass(LoyaltyTransaction.class);
            verify(transactionRepository, times(2)).saveAndFlush(transactions.capture());
            assertThat(transactions.getAllValues()).extracting(LoyaltyTransaction::getType)
                    .containsExactly(LoyaltyTransactionType.ORDER_EARN, LoyaltyTransactionType.AI_REFUND_PURCHASE);
            assertThat(transactions.getAllValues()).extracting(LoyaltyTransaction::getPoints).containsExactly(25, 5);
        }
    }

    // ================= grantWelcomePoints =================
    @Nested
    class GrantWelcomePoints {

        // UTCID01
        @Test
        void grantWelcomePoints_firstTime_shouldCreditTenPoints() {
            when(transactionRepository.existsByCustomer_IdAndType(customerId, LoyaltyTransactionType.WELCOME)).thenReturn(false);
            givenCustomerReference();
            when(walletRepository.findBalance(customerId)).thenReturn(Optional.of(10));

            boolean granted = loyaltyService.grantWelcomePoints(customerId);

            assertThat(granted).isTrue();
            verify(walletRepository).createIfMissing(customerId);
            verify(walletRepository).credit(customerId, 10);
            LoyaltyTransaction transaction = savedTransaction();
            assertThat(transaction.getType()).isEqualTo(LoyaltyTransactionType.WELCOME);
            assertThat(transaction.getPoints()).isEqualTo(10);
            assertThat(transaction.getBalanceAfter()).isEqualTo(10);
            assertThat(transaction.getNote()).isEqualTo("Điểm chào mừng");
            assertThat(transaction.getOrder()).isNull();
            assertThat(transaction.getAiUsage()).isNull();
        }

        // UTCID02
        @Test
        void grantWelcomePoints_alreadyGranted_shouldReturnFalseWithoutCredit() {
            when(transactionRepository.existsByCustomer_IdAndType(customerId, LoyaltyTransactionType.WELCOME)).thenReturn(true);

            assertThat(loyaltyService.grantWelcomePoints(customerId)).isFalse();
            verifyNoInteractions(walletRepository);
            verify(transactionRepository, never()).saveAndFlush(any());
        }

        // UTCID03
        @Test
        void grantWelcomePoints_configuredAsZero_shouldReturnFalseWithoutQuerying() {
            properties.setWelcomePoints(0);

            assertThat(loyaltyService.grantWelcomePoints(customerId)).isFalse();
            verifyNoInteractions(walletRepository, transactionRepository);
        }
    }

    // ================= getBalance =================
    @Nested
    class GetBalance {

        // UTCID01
        @Test
        void getBalance_existingWallet_shouldReturnBalance() {
            when(walletRepository.findBalance(customerId)).thenReturn(Optional.of(25));

            assertThat(loyaltyService.getBalance(customerId)).isEqualTo(25);
        }

        // UTCID02
        @Test
        void getBalance_noWallet_shouldReturnZero() {
            when(walletRepository.findBalance(customerId)).thenReturn(Optional.empty());

            assertThat(loyaltyService.getBalance(customerId)).isZero();
        }
    }

    // ================= getTransactions =================
    @Nested
    class GetTransactions {

        // UTCID01
        @Test
        void getTransactions_customerWithHistory_shouldReturnRepositoryPageNewestFirst() {
            Pageable pageable = PageRequest.of(0, 20);
            LoyaltyTransaction welcome = new LoyaltyTransaction();
            welcome.setType(LoyaltyTransactionType.WELCOME);
            welcome.setPoints(10);
            LoyaltyTransaction aiSpend = new LoyaltyTransaction();
            aiSpend.setType(LoyaltyTransactionType.AI_SPEND);
            aiSpend.setPoints(-2);
            Page<LoyaltyTransaction> page = new PageImpl<>(List.of(aiSpend, welcome), pageable, 2);
            when(transactionRepository.findByCustomer_IdOrderByCreatedAtDesc(customerId, pageable)).thenReturn(page);

            Page<LoyaltyTransaction> result = loyaltyService.getTransactions(customerId, pageable);

            assertThat(result).isSameAs(page);
            assertThat(result.getContent()).extracting(LoyaltyTransaction::getPoints).containsExactly(-2, 10);
        }

        // UTCID02
        @Test
        void getTransactions_customerWithoutHistory_shouldReturnEmptyPage() {
            Pageable pageable = PageRequest.of(0, 20);
            when(transactionRepository.findByCustomer_IdOrderByCreatedAtDesc(customerId, pageable))
                    .thenReturn(Page.empty(pageable));

            Page<LoyaltyTransaction> result = loyaltyService.getTransactions(customerId, pageable);

            assertThat(result.getContent()).isEmpty();
            assertThat(result.getTotalElements()).isZero();
        }
    }

    // ================= expectedOrderPoints =================
    @Nested
    class ExpectedOrderPoints {

        // UTCID01
        @Test
        void expectedOrderPoints_regularCustomer_shouldReturnRevenueDividedBy10000() {
            givenNoOrderGoingOrDelivered(false);

            assertThat(loyaltyService.expectedOrderPoints(customerId, new BigDecimal("150000"))).isEqualTo(15);
        }

        // UTCID02
        @Test
        void expectedOrderPoints_firstOrder_shouldReturnDoublePoints() {
            givenNoOrderGoingOrDelivered(true);

            assertThat(loyaltyService.expectedOrderPoints(customerId, new BigDecimal("150000"))).isEqualTo(30);
        }

        // UTCID03
        @Test
        void expectedOrderPoints_zeroRevenue_shouldReturnZero() {
            givenNoOrderGoingOrDelivered(false);

            assertThat(loyaltyService.expectedOrderPoints(customerId, BigDecimal.ZERO)).isZero();
        }

        // UTCID04
        @Test
        void expectedOrderPoints_negativeRevenue_shouldReturnZero() {
            givenNoOrderGoingOrDelivered(false);

            assertThat(loyaltyService.expectedOrderPoints(customerId, new BigDecimal("-50000"))).isZero();
        }

        // UTCID05
        @Test
        void expectedOrderPoints_vndPerPointConfiguredAsZero_shouldReturnZero() {
            properties.setVndPerPoint(BigDecimal.ZERO);
            givenNoOrderGoingOrDelivered(false);

            assertThat(loyaltyService.expectedOrderPoints(customerId, new BigDecimal("150000"))).isZero();
        }

        // UTCID06
        @Test
        void expectedOrderPoints_earlierOrderStillPending_shouldShowNormalPoints() {
            // Order A (shown as 50 x 2 = 100 points) is still waiting for delivery and nothing is delivered yet:
            // the bonus is A's, so the next order of 300,000 VND is shown with 30 points, not 60.
            givenNoOrderGoingOrDelivered(false);

            assertThat(loyaltyService.expectedOrderPoints(customerId, new BigDecimal("300000"))).isEqualTo(30);
        }

        // UTCID07
        @Test
        void expectedOrderPoints_onlyCancelledOrReturnedOrders_shouldShowDoublePoints() {
            // Earlier orders were cancelled or returned: they are not in the statuses asked for, so none counts
            // and the next order still gets the first-order bonus.
            givenNoOrderGoingOrDelivered(true);

            assertThat(loyaltyService.expectedOrderPoints(customerId, new BigDecimal("300000"))).isEqualTo(60);
            assertThat(GOING_OR_DELIVERED).doesNotContain(OrderStatus.CANCELLED, OrderStatus.RETURNED);
        }
    }
}
