package com.manhnv.capstonebakerai.recipe.event;

import java.util.UUID;

/**
 * Published synchronously by {@code RecipeDeletionHelper.hardDelete}, inside its transaction and
 * before any recipe row is deleted. Modules that keep rows pointing at the recipe (video renders,
 * extraction quality) listen with a plain {@code @EventListener} and clear that data,
 * so the recipe module does not need to know about their tables.
 */
public record RecipeDeletingEvent(UUID recipeId) {
}
