package com.manhnv.capstonebakerai.recipe.service;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Vegetarian status of recipes, derived from their ingredients (no column of its own). */
public interface RecipeDietService {

    VegetarianStatus getStatusByRecipeId(UUID recipeId);

    /** Every requested recipe gets a status; a recipe without ingredients is UNKNOWN. */
    Map<UUID, VegetarianStatus> getStatusByRecipeIds(Collection<UUID> recipeIds);

    /** True only for a signed-in customer whose diet is vegetarian; false for guests and staff. */
    boolean currentCustomerVegetarian();
}
