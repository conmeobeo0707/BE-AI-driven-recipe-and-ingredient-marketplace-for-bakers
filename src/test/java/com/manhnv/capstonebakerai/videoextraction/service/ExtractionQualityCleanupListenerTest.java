package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ExtractionQualityCleanupListenerTest {

    @Test
    void onRecipeDeleting_recipeDeletingEvent_shouldClearItsQuality() {
        RecipeVideoExtractionJobRepository jobRepository = mock(RecipeVideoExtractionJobRepository.class);
        UUID recipeId = UUID.randomUUID();

        new ExtractionQualityCleanupListener(jobRepository).onRecipeDeleting(new RecipeDeletingEvent(recipeId));

        verify(jobRepository).clearQualityByRecipeId(recipeId);
    }
}
