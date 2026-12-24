package com.manhnv.capstonebakerai.videoextraction.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.common.exception.RetryLaterException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeService;
import com.manhnv.capstonebakerai.videoextraction.client.ExtractionCancelledException;
import com.manhnv.capstonebakerai.videoextraction.client.GeminiVideoClient;
import com.manhnv.capstonebakerai.videoextraction.client.R2SourceStream;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.client.RecipeExtractionPrompt;
import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionSaveResponse;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import com.manhnv.capstonebakerai.videoextraction.mapper.RecipeVideoExtractionMapper;
import com.manhnv.capstonebakerai.videoextraction.service.ExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.service.ExtractedRecipeMatcher;
import com.manhnv.capstonebakerai.videoextraction.service.ExtractedRecipeSanitizer;
import com.manhnv.capstonebakerai.videoextraction.service.RecipeQualityJson;
import com.manhnv.capstonebakerai.videoextraction.service.RecipeVideoExtractionJobBilling;
import com.manhnv.capstonebakerai.videoextraction.service.RecipeVideoExtractionJobCompleter;
import com.manhnv.capstonebakerai.videoextraction.service.RecipeVideoExtractionJobDispatcher;
import com.manhnv.capstonebakerai.videoextraction.service.RecipeVideoExtractionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecipeVideoExtractionServiceImpl implements RecipeVideoExtractionService {

    private final RecipeVideoExtractionProperties properties;
    private final MediaRepository mediaRepository;
    private final R2StorageService storageService;
    private final GeminiVideoClient geminiClient;
    private final ExtractedRecipeSanitizer sanitizer;
    private final ExtractedRecipeMatcher matcher;
    private final RecipeService recipeService;
    private final CustomerRepository customerRepository;
    private final RecipeRepository recipeRepository;
    private final RecipeVideoExtractionJobRepository jobRepository;
    private final RecipeVideoExtractionJobBilling jobBilling;
    private final RecipeVideoExtractionJobCompleter jobCompleter;
    private final RecipeVideoExtractionJobDispatcher jobDispatcher;
    private final RecipeQualityJson qualityJson;

    @Override
    public RecipeVideoExtractionJobResponse submit(UUID mediaId) {
        UUID userId = SecurityUtils.getCurrentUserId();
        UUID customerId = customerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new AppException(CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND))
                .getId();
        VideoSource source = prepare(mediaId);
        String activeKey = userId + ":" + mediaId;

        Optional<RecipeVideoExtractionJob> existing = reusableJob(activeKey);
        if (existing.isPresent()) {
            return toResponse(existing.get(), true);
        }

        RecipeVideoExtractionJob job;
        try {
            job = jobBilling.open(userId, customerId, mediaId, activeKey);
        } catch (DataIntegrityViolationException exception) {
            return jobRepository.findByActiveKey(activeKey)
                    .map(reused -> toResponse(reused, true))
                    .orElseThrow(() -> exception);
        }

        UUID jobId = job.getId();
        try {
            jobDispatcher.dispatch(() -> process(jobId, userId, source));
        } catch (RejectedExecutionException exception) {
            log.warn("Recipe video extraction queue is full, rejecting job {}", jobId);
            fail(jobId, RecipeVideoExtractionErrorCode.EXTRACTION_BUSY, true);
            throw new RetryLaterException(RecipeVideoExtractionErrorCode.EXTRACTION_BUSY, properties.getBusyRetryAfter());
        }
        return toResponse(job, false);
    }

    @Override
    public RecipeVideoExtractionJobResponse getJob(UUID jobId) {
        return jobRepository.findByIdAndUserId(jobId, SecurityUtils.getCurrentUserId())
                .map(job -> toResponse(job, false))
                .orElseThrow(() -> new AppException(RecipeVideoExtractionErrorCode.JOB_NOT_FOUND));
    }

    @Override
    public void failStaleJobs() {
        LocalDateTime now = LocalDateTime.now();
        for (UUID jobId : jobRepository.findPendingIdsCreatedBefore(now.minus(properties.getQueueTimeout()))) {
            log.warn("Recipe video extraction job {} waited longer than {}, marking it failed",
                    jobId, properties.getQueueTimeout());
            failStale(jobId, RecipeVideoExtractionJobStatus.PENDING, RecipeVideoExtractionErrorCode.EXTRACTION_BUSY);
        }
        for (UUID jobId : jobRepository.findProcessingIdsStartedBefore(now.minus(properties.getJobTimeout()))) {
            log.warn("Recipe video extraction job {} ran longer than {}, marking it failed",
                    jobId, properties.getJobTimeout());
            failStale(jobId, RecipeVideoExtractionJobStatus.PROCESSING, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        }
    }

    void process(UUID jobId, UUID userId, VideoSource source) {
        if (jobRepository.markProcessing(jobId, LocalDateTime.now()) == 0) {
            return;
        }
        try {
            ExtractedRecipe extracted = extract(source,
                    () -> jobRepository.existsByIdAndStatus(jobId, RecipeVideoExtractionJobStatus.PROCESSING));
            if (!extracted.isBakingRecipe()) {
                throw new AppException(RecipeVideoExtractionErrorCode.NOT_A_RECIPE);
            }
            jobCompleter.complete(jobId, source.mediaId(), userId, extracted);
        } catch (ExtractionCancelledException exception) {
            log.warn("Recipe video extraction job {} was closed while it was running, stopped calling AI", jobId);
        } catch (RecipeVideoExtractionJobCompleter.JobNoLongerActiveException exception) {
            log.warn("Recipe video extraction job {} finished after it was closed, recipe discarded", jobId);
        } catch (AppException exception) {
            fail(jobId, exception.getErrorCode(), !keepsPoints(exception));
        } catch (RuntimeException exception) {
            log.error("Recipe video extraction job {} failed", jobId, exception);
            fail(jobId, RecipeVideoExtractionErrorCode.EXTRACTION_FAILED, true);
        }
    }

    private void fail(UUID jobId, ErrorCode errorCode, boolean refund) {
        close(jobId, errorCode, () -> jobBilling.fail(jobId, errorCode, refund));
    }

    private void failStale(UUID jobId, RecipeVideoExtractionJobStatus status, ErrorCode errorCode) {
        close(jobId, errorCode, () -> jobBilling.failStale(jobId, status, errorCode));
    }

    private void close(UUID jobId, ErrorCode errorCode, Runnable closing) {
        try {
            closing.run();
        } catch (RuntimeException exception) {
            log.error("Could not close recipe video extraction job {} with {}, the sweeper will retry",
                    jobId, errorCode.getCode(), exception);
        }
    }

    private Optional<RecipeVideoExtractionJob> reusableJob(String activeKey) {
        Optional<RecipeVideoExtractionJob> existing = jobRepository.findByActiveKey(activeKey);
        if (existing.isEmpty()) {
            return existing;
        }
        RecipeVideoExtractionJob job = existing.get();
        if (job.getStatus() == RecipeVideoExtractionJobStatus.SUCCEEDED
                && (job.getRecipeId() == null || !recipeRepository.existsById(job.getRecipeId()))) {
            jobRepository.releaseActiveKey(job.getId());
            return Optional.empty();
        }
        return existing;
    }

    private RecipeVideoExtractionJobResponse toResponse(RecipeVideoExtractionJob job, boolean reused) {
        RecipeVideoExtractionSaveResponse result = null;
        if (job.getStatus() == RecipeVideoExtractionJobStatus.SUCCEEDED && job.getRecipeId() != null
                && recipeRepository.existsById(job.getRecipeId())) {
            result = new RecipeVideoExtractionSaveResponse(recipeService.getDetail(job.getRecipeId()),
                    quality(job).withoutSources());
        }
        return RecipeVideoExtractionMapper.toJobDTO(job, reused, result);
    }

    @Override
    public RecipeVideoExtractionResponse preview(UUID mediaId) {
        return matcher.match(mediaId, extract(prepare(mediaId), () -> true), false);
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeQualityResponse quality(UUID recipeId) {
        requireOwner(recipeId);
        return jobRepository.findFirstByRecipeId(recipeId)
                .map(this::quality)
                .orElseGet(RecipeQualityResponse::none);
    }

    // Jobs that finished before quality was stored have none.
    private RecipeQualityResponse quality(RecipeVideoExtractionJob job) {
        RecipeQualityResponse stored = qualityJson.read(job.getQuality());
        return stored != null ? stored : RecipeQualityResponse.none();
    }

    private void requireOwner(UUID recipeId) {
        Recipe recipe = recipeRepository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        if (recipe.getUser() == null || !SecurityUtils.getCurrentUserId().equals(recipe.getUser().getUserId())) {
            throw new AppException(RecipeErrorCode.RECIPE_ACCESS_DENIED);
        }
    }

    private VideoSource prepare(UUID mediaId) {
        if (!properties.isEnabled() || properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new AppException(RecipeVideoExtractionErrorCode.EXTRACTION_NOT_CONFIGURED);
        }

        Media media = mediaRepository.findById(mediaId)
                .orElseThrow(() -> new AppException(RecipeVideoExtractionErrorCode.MEDIA_NOT_FOUND));
        if (!SecurityUtils.getCurrentUserId().equals(media.getUploadedBy())) {
            throw new AppException(RecipeVideoExtractionErrorCode.MEDIA_ACCESS_DENIED);
        }
        if (media.getType() != MediaType.VIDEO) {
            throw new AppException(RecipeVideoExtractionErrorCode.MEDIA_NOT_VIDEO);
        }

        String objectKey = storageService.publicObjectKey(media.getUrl())
                .orElseThrow(() -> new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE));
        String mimeType = mimeTypeOf(objectKey);
        try {
            if (storageService.contentLength(R2BucketType.PUBLIC, objectKey) > properties.getMaxVideoBytes()) {
                throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_TOO_LARGE);
            }
        } catch (SdkException exception) {
            log.warn("Could not read video {} from R2: {}", objectKey, exception.getMessage());
            throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        }
        return new VideoSource(mediaId, objectKey, mimeType);
    }

    private ExtractedRecipe extract(VideoSource source, BooleanSupplier stillWanted) {
        String prompt = RecipeExtractionPrompt.build(matcher.categoryNameHints());
        RawExtractedRecipe raw = null;
        // The video is streamed from R2 to Gemini instead of being loaded into memory. Once the upload has read
        // it to the end, the R2 connection is released; closing the stream also releases it after a failure.
        try (ResponseInputStream<GetObjectResponse> object =
                     storageService.openStream(R2BucketType.PUBLIC, source.objectKey())) {
            Long contentLength = object.response().contentLength();
            if (contentLength == null || contentLength <= 0) {
                log.warn("Video {} in R2 has no content length", source.objectKey());
                throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
            }
            if (contentLength > properties.getMaxVideoBytes()) {
                throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_TOO_LARGE);
            }
            raw = geminiClient.extractRecipe(
                    new R2SourceStream(object, contentLength), source.mimeType(), prompt, stillWanted);
        } catch (SdkException exception) {
            log.warn("Could not read video {} from R2: {}", source.objectKey(), exception.getMessage());
            throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        } catch (IOException exception) {
            // Only close() throws IOException here; a result that is already in hand is still valid.
            log.warn("Could not close the R2 stream of video {}: {}", source.objectKey(), exception.getMessage());
            if (raw == null) {
                throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
            }
        }

        if (raw == null || raw.isBakingRecipe() == null) {
            log.warn("Gemini recipe extraction returned no isBakingRecipe flag for media {}", source.mediaId());
            throw new AppException(RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        }
        ExtractedRecipe extracted = sanitizer.sanitize(raw);
        if (extracted.isBakingRecipe() && !extracted.isUsable()) {
            log.warn("Gemini recipe for media {} has no title, ingredients or steps", source.mediaId());
            throw new AppException(RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        }
        return extracted;
    }

    private static boolean keepsPoints(RuntimeException exception) {
        return exception instanceof AppException appException
                && (appException.getErrorCode() == RecipeVideoExtractionErrorCode.AI_REFUSED
                || appException.getErrorCode() == RecipeVideoExtractionErrorCode.NOT_A_RECIPE);
    }

    private static String mimeTypeOf(String objectKey) {
        int dot = objectKey.lastIndexOf('.');
        String extension = dot < 0 ? "" : objectKey.substring(dot + 1).toLowerCase(Locale.ROOT);
        return switch (extension) {
            case "mp4", "m4v" -> "video/mp4";
            case "mov" -> "video/mov";
            case "webm" -> "video/webm";
            default -> throw new AppException(RecipeVideoExtractionErrorCode.UNSUPPORTED_VIDEO_TYPE);
        };
    }

    record VideoSource(UUID mediaId, String objectKey, String mimeType) {
    }
}
