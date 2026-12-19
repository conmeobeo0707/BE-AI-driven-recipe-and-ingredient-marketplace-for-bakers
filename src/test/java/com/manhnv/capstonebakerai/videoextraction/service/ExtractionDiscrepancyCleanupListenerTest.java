package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeExtractionDiscrepancyRepository;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ExtractionDiscrepancyCleanupListenerTest {

    @Test
    void onRecipeDeleting_recipeDeletingEvent_shouldDeleteItsDiscrepancies() {
        RecipeExtractionDiscrepancyRepository repository = mock(RecipeExtractionDiscrepancyRepository.class);
        UUID recipeId = UUID.randomUUID();

        new ExtractionDiscrepancyCleanupListener(repository).onRecipeDeleting(new RecipeDeletingEvent(recipeId));

        verify(repository).deleteByRecipeId(recipeId);
    }
}
