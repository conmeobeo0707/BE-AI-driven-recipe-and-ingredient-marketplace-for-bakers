package com.manhnv.capstonebakerai.videoextraction.service;

import java.math.BigDecimal;
import java.util.Map;
import com.manhnv.capstonebakerai.videoextraction.service.impl.RecipeVideoExtractionServiceImpl;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.RetryLaterException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.loyalty.exception.LoyaltyErrorCode;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeService;
import com.manhnv.capstonebakerai.testsupport.R2Objects;
import com.manhnv.capstonebakerai.videoextraction.client.ExtractionCancelledException;
import com.manhnv.capstonebakerai.videoextraction.client.GeminiVideoClient;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecipeVideoExtractionChargeTest {

    private final RecipeVideoExtractionProperties properties = new RecipeVideoExtractionProperties();
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final R2StorageService storageService = mock(R2StorageService.class);
    private final GeminiVideoClient geminiClient = mock(GeminiVideoClient.class);
    private final ExtractedRecipeMatcher matcher = mock(ExtractedRecipeMatcher.class);
    private final ExtractedRecipePersister persister = mock(ExtractedRecipePersister.class);
    private final RecipeService recipeService = mock(RecipeService.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final LoyaltyService loyaltyService = mock(LoyaltyService.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final RecipeVideoExtractionJobFixture jobs = new RecipeVideoExtractionJobFixture();

    private final RecipeVideoExtractionServiceImpl service = new RecipeVideoExtractionServiceImpl(
            properties, mediaRepository, storageService, geminiClient, RecipeVideoExtractionJobFixture.sanitizer(),
            matcher, recipeService, customerRepository,
            recipeRepository, jobs.repository, jobs.billing(loyaltyService), jobs.completer(persister), jobs.dispatcher,
            jobs.qualityJson);

    private final UUID userId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private final UUID usageId = UUID.randomUUID();
    private final UUID mediaId = UUID.randomUUID();
    private MockedStatic<SecurityUtils> security;

    @BeforeEach
    void setUp() {
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        security = mockStatic(SecurityUtils.class);
        security.when(SecurityUtils::getCurrentUserId).thenReturn(userId);
        Customer customer = new Customer();
        customer.setId(customerId);
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(customer));
        when(loyaltyService.chargeForAi(customerId, AiFeature.RECIPE_VIDEO)).thenReturn(usageId);
        when(matcher.categoryNameHints()).thenReturn(List.of());
        givenVideo("videos/cake.mp4");
    }

    @AfterEach
    void tearDown() {
        security.close();
    }

    @Test
    void submit_bakingVideo_shouldChargeAndReturnSavedRecipe() {
        UUID recipeId = givenSavedRecipe();
        when(geminiClient.extractRecipe(any(), eq("video/mp4"), anyString(), any())).thenReturn(recipe(true));

        assertThat(RecipeVideoExtractionJobFixture.extractAndSave(service, mediaId).recipe().getId()).isEqualTo(recipeId);

        verify(loyaltyService).chargeForAi(customerId, AiFeature.RECIPE_VIDEO);
        verify(loyaltyService, never()).refundAiError(any(), any());
        assertThat(jobs.only().getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.SUCCEEDED);
        assertThat(jobs.only().getRecipeId()).isEqualTo(recipeId);
    }

    @Test
    void submit_newVideo_shouldReturnPendingJobBeforeAiRuns() {
        jobs.runImmediately = false;

        RecipeVideoExtractionJobResponse response = service.submit(mediaId);

        assertThat(response.status()).isEqualTo(RecipeVideoExtractionJobStatus.PENDING);
        assertThat(response.result()).isNull();
        verify(loyaltyService).chargeForAi(customerId, AiFeature.RECIPE_VIDEO);
        verifyNoInteractions(geminiClient);
        assertThat(jobs.queued).hasSize(1);
    }

    @Test
    void submit_jobStillRunning_shouldReturnSameJobWithoutChargingAgain() {
        jobs.runImmediately = false;

        RecipeVideoExtractionJobResponse first = service.submit(mediaId);
        RecipeVideoExtractionJobResponse second = service.submit(mediaId);

        assertThat(second.jobId()).isEqualTo(first.jobId());
        assertThat(first.reused()).isFalse();
        assertThat(second.reused()).isTrue();
        assertThat(service.getJob(first.jobId()).reused()).isFalse();
        verify(loyaltyService, times(1)).chargeForAi(any(), any());
        assertThat(jobs.queued).hasSize(1);
    }

    @Test
    void submit_afterSuccess_shouldReturnSameRecipe() {
        UUID recipeId = givenSavedRecipe();
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenReturn(recipe(true));

        RecipeVideoExtractionJobResponse first = service.submit(mediaId);
        RecipeVideoExtractionJobResponse second = service.submit(mediaId);

        assertThat(second.jobId()).isEqualTo(first.jobId());
        assertThat(second.status()).isEqualTo(RecipeVideoExtractionJobStatus.SUCCEEDED);
        assertThat(second.result().recipe().getId()).isEqualTo(recipeId);
        verify(loyaltyService, times(1)).chargeForAi(any(), any());
        verify(persister, times(1)).save(any(), any(), any());
    }

    @Test
    void submit_afterRecipeWasDeleted_shouldStartNewJob() {
        UUID recipeId = givenSavedRecipe();
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenReturn(recipe(true));
        RecipeVideoExtractionJobResponse first = service.submit(mediaId);
        when(recipeRepository.existsById(recipeId)).thenReturn(false);

        RecipeVideoExtractionJobResponse second = service.submit(mediaId);

        assertThat(second.jobId()).isNotEqualTo(first.jobId());
        verify(loyaltyService, times(2)).chargeForAi(any(), any());
    }

    @Test
    void submit_afterFailure_shouldStartNewJob() {
        when(geminiClient.extractRecipe(any(), any(), any(), any()))
                .thenThrow(new AppException(RecipeVideoExtractionErrorCode.AI_TIMEOUT));

        RecipeVideoExtractionJobResponse first = service.submit(mediaId);
        RecipeVideoExtractionJobResponse second = service.submit(mediaId);

        assertThat(second.jobId()).isNotEqualTo(first.jobId());
        verify(loyaltyService, times(2)).chargeForAi(any(), any());
        verify(loyaltyService, times(2)).refundAiError(eq(usageId), any());
    }

    @Test
    void submit_aiFails_shouldRefund() {
        when(geminiClient.extractRecipe(any(), any(), any(), any()))
                .thenThrow(new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE));

        RecipeVideoExtractionJobResponse job = service.getJob(service.submit(mediaId).jobId());

        assertThat(job.status()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
        assertThat(job.errorCode()).isEqualTo("AI_UNAVAILABLE");
        verify(loyaltyService).refundAiError(eq(usageId), any());
        verifyNoInteractions(persister);
        assertThat(jobs.only().getActiveKey()).isNull();
    }

    @Test
    void submit_recipeWithoutIngredients_shouldFailAndRefund() {
        RawExtractedRecipe full = recipe(true);
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenReturn(new RawExtractedRecipe(null, null, true, null, full.title(),
                null, null, null, null, null, null, null, null, List.of(), List.of(), full.steps()));

        RecipeVideoExtractionJobResponse job = service.getJob(service.submit(mediaId).jobId());

        assertThat(job.errorCode()).isEqualTo("AI_INVALID_RESPONSE");
        verify(loyaltyService).refundAiError(eq(usageId), any());
        verifyNoInteractions(persister);
    }

    @Test
    void submit_videoNotARecipe_shouldKeepPoints() {
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenReturn(recipe(false));

        assertThatThrownBy(() -> RecipeVideoExtractionJobFixture.extractAndSave(service, mediaId))
                .isInstanceOfSatisfying(AppException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(RecipeVideoExtractionErrorCode.NOT_A_RECIPE));

        verify(loyaltyService, never()).refundAiError(any(), any());
        verifyNoInteractions(persister);
    }

    @Test
    void submit_invalidVideo_shouldNotCharge() {
        givenVideo("videos/cake.avi");

        assertThatThrownBy(() -> service.submit(mediaId)).isInstanceOf(AppException.class);

        verify(loyaltyService, never()).chargeForAi(any(), any());
        verifyNoInteractions(geminiClient);
        assertThat(jobs.jobs).isEmpty();
    }

    @Test
    void submit_insufficientPoints_shouldFailAtOnceWithoutCallingAi() {
        when(loyaltyService.chargeForAi(customerId, AiFeature.RECIPE_VIDEO))
                .thenThrow(new AppException(LoyaltyErrorCode.INSUFFICIENT_POINTS));

        assertThatThrownBy(() -> service.submit(mediaId))
                .isInstanceOfSatisfying(AppException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(LoyaltyErrorCode.INSUFFICIENT_POINTS));

        assertThat(jobs.queued).isEmpty();
        verifyNoInteractions(geminiClient);
    }

    @Test
    void submit_savingFails_shouldRefund() {
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenReturn(recipe(true));
        when(persister.save(any(), any(), any())).thenThrow(new IllegalStateException("db down"));

        RecipeVideoExtractionJobResponse job = service.getJob(service.submit(mediaId).jobId());

        assertThat(job.status()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
        assertThat(job.errorCode()).isEqualTo("EXTRACTION_FAILED");
        verify(loyaltyService).refundAiError(eq(usageId), any());
    }

    @Test
    void submit_queueFull_shouldRefundAndReject() {
        doThrow(new RejectedExecutionException("full")).when(jobs.dispatcher).dispatch(any());

        assertThatThrownBy(() -> service.submit(mediaId))
                .isInstanceOfSatisfying(RetryLaterException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo(RecipeVideoExtractionErrorCode.EXTRACTION_BUSY);
                    assertThat(error.retryAfterSeconds()).isEqualTo(120);
                });

        verify(loyaltyService).refundAiError(eq(usageId), any());
        assertThat(jobs.only().getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
    }

    @Test
    void getJob_jobOfAnotherUser_shouldThrowJobNotFound() {
        jobs.runImmediately = false;
        UUID jobId = service.submit(mediaId).jobId();
        security.when(SecurityUtils::getCurrentUserId).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> service.getJob(jobId))
                .isInstanceOfSatisfying(AppException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(RecipeVideoExtractionErrorCode.JOB_NOT_FOUND));
    }

    @Test
    void failStaleJobs_waitedTooLong_shouldFailAsBusyAndRefundOnce() {
        jobs.runImmediately = false;
        properties.setQueueTimeout(Duration.ofMinutes(30));
        service.submit(mediaId);
        RecipeVideoExtractionJob job = jobs.only();
        job.setCreatedAt(LocalDateTime.now().minusMinutes(31));

        service.failStaleJobs();
        service.failStaleJobs();

        assertThat(job.getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
        assertThat(job.getErrorCode()).isEqualTo("EXTRACTION_BUSY");
        verify(loyaltyService, times(1)).refundAiError(eq(usageId), any());
    }

    @Test
    void failStaleJobs_ranTooLong_shouldFailAsTimeoutAndRefundOnce() {
        RecipeVideoExtractionJob job = givenProcessingJob(LocalDateTime.now().minusMinutes(40), LocalDateTime.now().minusMinutes(31));

        service.failStaleJobs();
        service.failStaleJobs();

        assertThat(job.getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
        assertThat(job.getErrorCode()).isEqualTo("AI_TIMEOUT");
        verify(loyaltyService, times(1)).refundAiError(eq(usageId), any());
    }

    @Test
    void failStaleJobs_waitedLongButJustStarted_shouldKeepRunning() {
        RecipeVideoExtractionJob job = givenProcessingJob(LocalDateTime.now().minusMinutes(50), LocalDateTime.now().minusMinutes(1));

        service.failStaleJobs();

        assertThat(job.getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.PROCESSING);
        verify(loyaltyService, never()).refundAiError(any(), any());
    }

    @Test
    void failStaleJobs_jobLeavesQueueDuringSweep_shouldKeepRunning() {
        RecipeVideoExtractionJob job = givenProcessingJob(LocalDateTime.now().minusMinutes(31), LocalDateTime.now());
        // The sweep read the job just before it left the queue.
        when(jobs.repository.findPendingIdsCreatedBefore(any())).thenReturn(List.of(job.getId()));

        service.failStaleJobs();

        assertThat(job.getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.PROCESSING);
        verify(loyaltyService, never()).refundAiError(any(), any());
    }

    @Test
    void submit_videoTooLong_shouldFailAndRefund() {
        when(geminiClient.extractRecipe(any(), any(), any(), any()))
                .thenThrow(new AppException(RecipeVideoExtractionErrorCode.VIDEO_TOO_LONG));

        RecipeVideoExtractionJobResponse job = service.getJob(service.submit(mediaId).jobId());

        assertThat(job.errorCode()).isEqualTo("VIDEO_TOO_LONG");
        verify(loyaltyService).refundAiError(eq(usageId), any());
    }

    @Test
    void process_jobClosedWhileRunning_shouldTellClientToStopAndRefundOnce() {
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenAnswer(inv -> {
            BooleanSupplier stillWanted = inv.getArgument(3);
            assertThat(stillWanted.getAsBoolean()).isTrue();
            jobs.only().setStartedAt(LocalDateTime.now().minusMinutes(31));
            service.failStaleJobs();
            assertThat(stillWanted.getAsBoolean()).isFalse();
            throw new ExtractionCancelledException();
        });

        service.submit(mediaId);

        assertThat(jobs.only().getErrorCode()).isEqualTo("AI_TIMEOUT");
        verify(loyaltyService, times(1)).refundAiError(eq(usageId), any());
        verifyNoInteractions(persister);
    }

    @Test
    void failStaleJobs_refundOfOneJobFails_shouldStillCloseTheOthers() {
        jobs.runImmediately = false;
        service.submit(mediaId);
        RecipeVideoExtractionJob broken = jobs.only();
        broken.setCreatedAt(LocalDateTime.now().minusMinutes(31));
        UUID otherUsageId = UUID.randomUUID();
        RecipeVideoExtractionJob other = RecipeVideoExtractionJob.builder().id(UUID.randomUUID()).userId(userId)
                .aiUsageId(otherUsageId).status(RecipeVideoExtractionJobStatus.PENDING)
                .createdAt(LocalDateTime.now().minusMinutes(31)).build();
        jobs.jobs.put(other.getId(), other);
        when(loyaltyService.refundAiError(eq(usageId), any())).thenThrow(new IllegalStateException("db down"));

        service.failStaleJobs();

        verify(loyaltyService).refundAiError(eq(usageId), any());
        verify(loyaltyService).refundAiError(eq(otherUsageId), any());
        assertThat(other.getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
    }

    @Test
    void failStaleJobs_freshJob_shouldStayPending() {
        jobs.runImmediately = false;
        service.submit(mediaId);

        service.failStaleJobs();

        assertThat(jobs.only().getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.PENDING);
        verify(loyaltyService, never()).refundAiError(any(), any());
    }

    @Test
    void failStaleJobs_lateWorkerAfterSweep_shouldNotSaveRecipe() {
        jobs.runImmediately = false;
        when(geminiClient.extractRecipe(any(), any(), any(), any())).thenReturn(recipe(true));
        when(persister.save(any(), any(), any())).thenReturn(new ExtractedRecipePersister.SavedRecipe(UUID.randomUUID(), Map.of()));
        service.submit(mediaId);
        RecipeVideoExtractionJob job = jobs.only();
        job.setStatus(RecipeVideoExtractionJobStatus.PROCESSING);
        when(jobs.repository.markProcessing(eq(job.getId()), any())).thenReturn(1);
        job.setCreatedAt(LocalDateTime.now().minusHours(1));
        service.failStaleJobs();

        jobs.queued.getFirst().run();

        assertThat(job.getStatus()).isEqualTo(RecipeVideoExtractionJobStatus.FAILED);
        assertThat(job.getRecipeId()).isNull();
        verify(loyaltyService, times(1)).refundAiError(eq(usageId), any());
    }

    private RecipeVideoExtractionJob givenProcessingJob(LocalDateTime createdAt, LocalDateTime startedAt) {
        jobs.runImmediately = false;
        service.submit(mediaId);
        RecipeVideoExtractionJob job = jobs.only();
        job.setStatus(RecipeVideoExtractionJobStatus.PROCESSING);
        job.setCreatedAt(createdAt);
        job.setStartedAt(startedAt);
        return job;
    }

    private UUID givenSavedRecipe() {
        UUID recipeId = UUID.randomUUID();
        when(persister.save(eq(mediaId), eq(userId), any())).thenReturn(new ExtractedRecipePersister.SavedRecipe(recipeId, Map.of()));
        when(recipeRepository.existsById(recipeId)).thenReturn(true);
        when(recipeService.getDetail(recipeId)).thenReturn(RecipeResponse.builder().id(recipeId).build());
        return recipeId;
    }

    private void givenVideo(String objectKey) {
        Media media = Media.builder().id(mediaId).type(MediaType.VIDEO).uploadedBy(userId).url("https://cdn/" + objectKey).build();
        when(mediaRepository.findById(mediaId)).thenReturn(Optional.of(media));
        when(storageService.publicObjectKey(media.getUrl())).thenReturn(Optional.of(objectKey));
        when(storageService.contentLength(R2BucketType.PUBLIC, objectKey)).thenReturn(1024L);
        when(storageService.openStream(R2BucketType.PUBLIC, objectKey)).thenAnswer(inv -> R2Objects.stream(new byte[]{1, 2, 3}));
    }

    private static RawExtractedRecipe recipe(boolean isRecipe) {
        return new RawExtractedRecipe(null, null, isRecipe, null, "Bánh", null, null, null, null, null, null, null, null, List.of(),
                List.of(new RawExtractedRecipe.Ingredient("i1", "Bột mì", "g", BigDecimal.TEN, null, null, null)),
                List.of(new RawExtractedRecipe.Step(1, "Trộn", null, 5, null, null, null, "PREPARATION", null, null)));
    }
}
