package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class RecipeVideoExtractionJobCompleter {

    private final ExtractedRecipePersister persister;
    private final RecipeVideoExtractionJobRepository jobRepository;
    private final SourceStatsCalculator sourceStatsCalculator;
    private final SourceStatsJson sourceStatsJson;

    @Transactional
    public UUID complete(UUID jobId, UUID mediaId, UUID userId, ExtractedRecipe extracted) {
        UUID recipeId = persister.save(mediaId, userId, extracted);
        String sourceStats = sourceStatsJson.write(sourceStatsCalculator.calculate(extracted.sourceTally()));
        if (jobRepository.markSucceeded(jobId, recipeId, sourceStats, LocalDateTime.now()) == 0) {
            throw new JobNoLongerActiveException(jobId);
        }
        return recipeId;
    }

    public static final class JobNoLongerActiveException extends RuntimeException {
        JobNoLongerActiveException(UUID jobId) {
            super("Recipe video extraction job " + jobId + " is no longer active", null, false, false);
        }
    }
}
