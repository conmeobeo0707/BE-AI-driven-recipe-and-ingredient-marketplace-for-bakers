package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Removes a recipe's video render records when the recipe is hard-deleted. */
@Component
@RequiredArgsConstructor
public class VideoRenderCleanupListener {

    private final RecipeVideoRenderRepository renderRepository;

    @EventListener
    public void onRecipeDeleting(RecipeDeletingEvent event) {
        renderRepository.deleteByRecipeId(event.recipeId());
    }
}
