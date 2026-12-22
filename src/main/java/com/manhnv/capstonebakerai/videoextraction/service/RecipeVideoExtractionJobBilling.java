package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Keeps a job and its points in step: a job exists only together with its charge, and a job is FAILED with a
 * refundable error only together with its refund.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecipeVideoExtractionJobBilling {

    private static final String REFUND_REASON = "AI gặp lỗi";

    private final RecipeVideoExtractionJobRepository jobRepository;
    private final LoyaltyService loyaltyService;

    /**
     * Creates the job and charges for it. The job is inserted first, so a second request for the same video waits
     * on the unique active key until this one is committed or rolled back, and is never charged twice.
     */
    @Transactional
    public RecipeVideoExtractionJob open(UUID userId, UUID customerId, UUID mediaId, String activeKey) {
        RecipeVideoExtractionJob job = jobRepository.saveAndFlush(RecipeVideoExtractionJob.builder()
                .userId(userId)
                .customerId(customerId)
                .mediaId(mediaId)
                .activeKey(activeKey)
                .status(RecipeVideoExtractionJobStatus.PENDING)
                .build());
        UUID usageId = loyaltyService.chargeForAi(customerId, AiFeature.RECIPE_VIDEO);
        jobRepository.attachAiUsage(job.getId(), usageId);
        job.setAiUsageId(usageId);
        return job;
    }

    /**
     * Closes an unfinished job as FAILED and refunds it if asked. When the refund fails the job stays unfinished,
     * so the sweeper tries both again.
     */
    @Transactional
    public void fail(UUID jobId, ErrorCode errorCode, boolean refund) {
        if (jobRepository.markFailed(jobId, errorCode.getCode(), errorCode.getMessage(), LocalDateTime.now()) == 0
                || !refund) {
            return;
        }
        UUID usageId = jobRepository.findById(jobId).map(RecipeVideoExtractionJob::getAiUsageId).orElse(null);
        if (usageId == null) {
            log.error("Recipe video extraction job {} has no AI usage to refund", jobId);
            return;
        }
        loyaltyService.refundAiError(usageId, REFUND_REASON);
    }
}
