package com.manhnv.capstonebakerai.loyalty.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.loyalty.exception.LoyaltyErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for PaidAiRunner.run (charge loyalty points before a paid AI call, refund on AI errors).
 * UTCID numbers match sheet "RunPaidAi" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class PaidAiRunnerTest {

    @Mock LoyaltyService loyaltyService;

    @InjectMocks PaidAiRunner paidAiRunner;

    private final UUID customerId = UUID.randomUUID();
    private final UUID usageId = UUID.randomUUID();

    // UTCID01
    @Test
    void run_aiSucceeds_shouldChargeOnceAndReturnResult() {
        when(loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE)).thenReturn(usageId);

        String result = paidAiRunner.run(customerId, AiFeature.INGREDIENT_IMAGE, () -> "detected", error -> false);

        assertThat(result).isEqualTo("detected");
        verify(loyaltyService).chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE);
        verify(loyaltyService, never()).refundAiError(any(), anyString());
    }

    // UTCID02
    @Test
    void run_aiFails_shouldRefundPointsAndRethrow() {
        when(loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE)).thenReturn(usageId);
        IllegalStateException failure = new IllegalStateException("model timeout");

        assertThatThrownBy(() -> paidAiRunner.run(customerId, AiFeature.INGREDIENT_IMAGE,
                () -> { throw failure; }, error -> false))
                .isSameAs(failure);
        verify(loyaltyService).refundAiError(usageId, "AI gặp lỗi");
    }

    // UTCID03
    @Test
    void run_aiFailsWithKeepPointsError_shouldNotRefund() {
        when(loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE)).thenReturn(usageId);
        IllegalStateException refusal = new IllegalStateException("refused");

        assertThatThrownBy(() -> paidAiRunner.run(customerId, AiFeature.INGREDIENT_IMAGE,
                () -> { throw refusal; }, error -> error == refusal))
                .isSameAs(refusal);
        verify(loyaltyService, never()).refundAiError(any(), anyString());
    }

    // UTCID04
    @Test
    void run_notEnoughPoints_shouldNotCallAi() {
        when(loyaltyService.chargeForAi(customerId, AiFeature.INGREDIENT_IMAGE))
                .thenThrow(new AppException(LoyaltyErrorCode.INSUFFICIENT_POINTS));
        AtomicBoolean aiCalled = new AtomicBoolean(false);

        assertThatThrownBy(() -> paidAiRunner.run(customerId, AiFeature.INGREDIENT_IMAGE,
                () -> { aiCalled.set(true); return "detected"; }, error -> false))
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(LoyaltyErrorCode.INSUFFICIENT_POINTS);
        assertThat(aiCalled).isFalse();
        verify(loyaltyService, never()).refundAiError(any(), anyString());
    }
}
