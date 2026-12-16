package com.manhnv.capstonebakerai.catalog.enums;

import java.util.Collection;

/**
 * Whether an ingredient (or a recipe, through its ingredients) suits a lacto-ovo vegetarian:
 * eggs, milk, butter, cheese and honey are VEGETARIAN; meat, fish, seafood, gelatin, lard,
 * fish sauce and the like are NON_VEGETARIAN. Untagged ingredients are UNKNOWN.
 */
public enum VegetarianStatus {
    VEGETARIAN,
    NON_VEGETARIAN,
    UNKNOWN;

    /**
     * Status of a recipe from its ingredients: one NON_VEGETARIAN ingredient makes it NON_VEGETARIAN;
     * it is VEGETARIAN only when it has ingredients and all of them are VEGETARIAN; otherwise UNKNOWN.
     */
    public static VegetarianStatus ofRecipe(Collection<VegetarianStatus> ingredientStatuses) {
        if (ingredientStatuses == null || ingredientStatuses.isEmpty()) {
            return UNKNOWN;
        }
        if (ingredientStatuses.contains(NON_VEGETARIAN)) {
            return NON_VEGETARIAN;
        }
        return ingredientStatuses.stream().allMatch(status -> status == VEGETARIAN) ? VEGETARIAN : UNKNOWN;
    }
}
