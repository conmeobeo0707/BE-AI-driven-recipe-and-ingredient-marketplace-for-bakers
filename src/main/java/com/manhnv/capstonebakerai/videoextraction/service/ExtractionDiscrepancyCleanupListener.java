package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import com.manhnv.capstonebakerai.videoextraction.repository.RecipeExtractionDiscrepancyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Removes a recipe's extraction discrepancies before the recipe rows are hard-deleted. */
@Component
@RequiredArgsConstructor
public class ExtractionDiscrepancyCleanupListener {

    private final RecipeExtractionDiscrepancyRepository discrepancyRepository;

    @EventListener
    public void onRecipeDeleting(RecipeDeletingEvent event) {
        discrepancyRepository.deleteByRecipeId(event.recipeId());
    }
}
