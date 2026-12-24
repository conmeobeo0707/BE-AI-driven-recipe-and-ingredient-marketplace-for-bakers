package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionSaveResponse;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

final class RecipeVideoExtractionJobFixture {

    final Map<UUID, RecipeVideoExtractionJob> jobs = new ConcurrentHashMap<>();
    final List<Runnable> queued = new ArrayList<>();
    final RecipeVideoExtractionJobRepository repository = mock(RecipeVideoExtractionJobRepository.class);
    final RecipeVideoExtractionJobDispatcher dispatcher = mock(RecipeVideoExtractionJobDispatcher.class);
    final RecipeQualityJson qualityJson = new RecipeQualityJson(tools.jackson.databind.json.JsonMapper.builder().build());
    boolean runImmediately = true;

    RecipeVideoExtractionJobFixture() {
        when(repository.saveAndFlush(any(RecipeVideoExtractionJob.class))).thenAnswer(inv -> {
            RecipeVideoExtractionJob job = inv.getArgument(0);
            if (job.getActiveKey() != null && jobs.values().stream()
                    .anyMatch(other -> job.getActiveKey().equals(other.getActiveKey()) && !other.getId().equals(job.getId()))) {
                throw new DataIntegrityViolationException("uk_recipe_video_extraction_job_active_key");
            }
            if (job.getId() == null) {
                job.setId(UUID.randomUUID());
            }
            if (job.getCreatedAt() == null) {
                job.setCreatedAt(LocalDateTime.now());
            }
            jobs.put(job.getId(), job);
            return job;
        });
        when(repository.findByActiveKey(anyString())).thenAnswer(inv -> jobs.values().stream()
                .filter(job -> inv.getArgument(0).equals(job.getActiveKey())).findFirst());
        when(repository.findById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(jobs.get(inv.<UUID>getArgument(0))));
        when(repository.findFirstByRecipeId(any(UUID.class))).thenAnswer(inv -> jobs.values().stream()
                .filter(job -> inv.getArgument(0).equals(job.getRecipeId())).findFirst());
        when(repository.findByIdAndUserId(any(UUID.class), any(UUID.class))).thenAnswer(inv ->
                Optional.ofNullable(jobs.get(inv.<UUID>getArgument(0)))
                        .filter(job -> job.getUserId().equals(inv.getArgument(1))));
        when(repository.attachAiUsage(any(UUID.class), any(UUID.class))).thenAnswer(inv -> update(inv.getArgument(0), job -> {
            job.setAiUsageId(inv.getArgument(1));
            return true;
        }));
        when(repository.releaseActiveKey(any(UUID.class))).thenAnswer(inv -> update(inv.getArgument(0), job -> {
            job.setActiveKey(null);
            return true;
        }));
        when(repository.markProcessing(any(UUID.class), any(LocalDateTime.class))).thenAnswer(inv -> update(inv.getArgument(0), job -> {
            if (job.getStatus() != RecipeVideoExtractionJobStatus.PENDING) {
                return false;
            }
            job.setStatus(RecipeVideoExtractionJobStatus.PROCESSING);
            job.setStartedAt(inv.getArgument(1));
            return true;
        }));
        when(repository.markSucceeded(any(UUID.class), any(UUID.class), nullable(String.class), any(LocalDateTime.class))).thenAnswer(inv ->
                update(inv.getArgument(0), job -> {
                    if (job.getStatus() != RecipeVideoExtractionJobStatus.PROCESSING) {
                        return false;
                    }
                    job.setStatus(RecipeVideoExtractionJobStatus.SUCCEEDED);
                    job.setRecipeId(inv.getArgument(1));
                    job.setQuality(inv.getArgument(2));
                    job.setFinishedAt(inv.getArgument(3));
                    return true;
                }));
        when(repository.markFailed(any(UUID.class), anyCollection(), anyString(), nullable(String.class), any(LocalDateTime.class))).thenAnswer(inv ->
                update(inv.getArgument(0), job -> {
                    if (!inv.<Collection<?>>getArgument(1).contains(job.getStatus())) {
                        return false;
                    }
                    job.setStatus(RecipeVideoExtractionJobStatus.FAILED);
                    job.setActiveKey(null);
                    job.setErrorCode(inv.getArgument(2));
                    job.setErrorMessage(inv.getArgument(3));
                    job.setFinishedAt(inv.getArgument(4));
                    return true;
                }));
        when(repository.existsByIdAndStatus(any(UUID.class), any(RecipeVideoExtractionJobStatus.class))).thenAnswer(inv ->
                jobs.containsKey(inv.<UUID>getArgument(0))
                        && jobs.get(inv.<UUID>getArgument(0)).getStatus() == inv.getArgument(1));
        when(repository.findProcessingIdsStartedBefore(any(LocalDateTime.class))).thenAnswer(inv -> jobs.values().stream()
                .filter(job -> job.getStatus() == RecipeVideoExtractionJobStatus.PROCESSING)
                .filter(job -> Objects.requireNonNullElse(job.getStartedAt(), job.getCreatedAt()).isBefore(inv.getArgument(0)))
                .map(RecipeVideoExtractionJob::getId)
                .toList());
        when(repository.findPendingIdsCreatedBefore(any(LocalDateTime.class))).thenAnswer(inv -> jobs.values().stream()
                .filter(job -> job.getStatus() == RecipeVideoExtractionJobStatus.PENDING)
                .filter(job -> job.getCreatedAt().isBefore(inv.getArgument(0)))
                .map(RecipeVideoExtractionJob::getId)
                .toList());
        doAnswer(inv -> {
            Runnable task = inv.getArgument(0);
            if (runImmediately) {
                task.run();
            } else {
                queued.add(task);
            }
            return null;
        }).when(dispatcher).dispatch(any(Runnable.class));
    }

    // No real transaction here: what is rolled back is tested in RecipeVideoExtractionJobBillingPostgresTest.
    RecipeVideoExtractionJobBilling billing(com.manhnv.capstonebakerai.loyalty.service.LoyaltyService loyaltyService) {
        return new RecipeVideoExtractionJobBilling(repository, loyaltyService);
    }

    static ExtractedRecipeSanitizer sanitizer() {
        IngredientNormalizer normalizer = new IngredientNormalizer();
        return new ExtractedRecipeSanitizer(new IngredientAmountReconciler(new UnitConverter(normalizer), normalizer));
    }

    RecipeVideoExtractionJobCompleter completer(ExtractedRecipePersister persister) {
        return new RecipeVideoExtractionJobCompleter(persister, repository, qualityJson);
    }

    RecipeVideoExtractionJob only() {
        assert jobs.size() == 1 : "expected exactly one job but found " + jobs.size();
        return jobs.values().iterator().next();
    }

    static RecipeVideoExtractionSaveResponse extractAndSave(RecipeVideoExtractionService service, UUID mediaId) {
        RecipeVideoExtractionJobResponse submitted = service.submit(mediaId);
        RecipeVideoExtractionJobResponse job = service.getJob(submitted.jobId());
        if (job.status() == RecipeVideoExtractionJobStatus.FAILED) {
            throw new AppException(RecipeVideoExtractionErrorCode.valueOf(job.errorCode()));
        }
        if (job.status() != RecipeVideoExtractionJobStatus.SUCCEEDED) {
            throw new IllegalStateException("Job did not finish: " + job.status());
        }
        return Objects.requireNonNull(job.result());
    }

    private int update(UUID id, java.util.function.Predicate<RecipeVideoExtractionJob> change) {
        RecipeVideoExtractionJob job = jobs.get(id);
        return job != null && change.test(job) ? 1 : 0;
    }
}
