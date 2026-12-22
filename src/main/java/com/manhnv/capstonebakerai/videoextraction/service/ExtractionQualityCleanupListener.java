package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeVideoExtractionJobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Removes a recipe's extraction quality before the recipe rows are hard-deleted. */
@Component
@RequiredArgsConstructor
public class ExtractionQualityCleanupListener {

    private final RecipeVideoExtractionJobRepository jobRepository;

    @EventListener
    public void onRecipeDeleting(RecipeDeletingEvent event) {
        jobRepository.clearQualityByRecipeId(event.recipeId());
    }
}
