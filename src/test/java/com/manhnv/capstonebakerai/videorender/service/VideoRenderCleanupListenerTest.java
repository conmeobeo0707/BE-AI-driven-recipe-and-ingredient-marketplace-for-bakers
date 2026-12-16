package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class VideoRenderCleanupListenerTest {

    @Test
    void OnRecipeDeleting_DeletesRendersOfThatRecipe() {
        RecipeVideoRenderRepository repository = mock(RecipeVideoRenderRepository.class);
        UUID recipeId = UUID.randomUUID();

        new VideoRenderCleanupListener(repository).onRecipeDeleting(new RecipeDeletingEvent(recipeId));

        verify(repository).deleteByRecipeId(recipeId);
    }
}
