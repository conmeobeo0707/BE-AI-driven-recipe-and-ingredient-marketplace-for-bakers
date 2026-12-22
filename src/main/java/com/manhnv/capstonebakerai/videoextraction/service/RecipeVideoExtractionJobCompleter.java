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
    private final RecipeQualityJson qualityJson;

    @Transactional
    public UUID complete(UUID jobId, UUID mediaId, UUID userId, ExtractedRecipe extracted) {
        ExtractedRecipePersister.SavedRecipe saved = persister.save(mediaId, userId, extracted);
        String quality = qualityJson.write(extracted.quality().withIngredientIds(saved.ingredientIds()));
        if (jobRepository.markSucceeded(jobId, saved.recipeId(), quality, LocalDateTime.now()) == 0) {
            throw new JobNoLongerActiveException(jobId);
        }
        return saved.recipeId();
    }

    public static final class JobNoLongerActiveException extends RuntimeException {
        JobNoLongerActiveException(UUID jobId) {
            super("Recipe video extraction job " + jobId + " is no longer active", null, false, false);
        }
    }
}
