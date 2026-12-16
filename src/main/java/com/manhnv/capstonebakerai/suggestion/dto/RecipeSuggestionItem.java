package com.manhnv.capstonebakerai.suggestion.dto;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RecipeSuggestionItem(
        UUID recipeId,
        String title,
        int matchedIngredientCount,
        int totalIngredientCount,
        double coverage,
        List<String> matchedIngredients,
        List<String> missingIngredients,
        // Allergens of the recipe's ingredients, and the part the customer declared (warning only).
        List<AllergenResponse> allergens,
        List<AllergenResponse> myAllergenWarnings,
        // Average of each ingredient's score: enough or unknown amount = 1, not enough = have / need, missing = 0.
        // Equals coverage when no amount was sent.
        double fulfillment,
        // How many times the recipe can be made from the amounts that could be compared (rounded down);
        // null when no amount could be compared. Missing ingredients are not part of it.
        BigDecimal batchRatio,
        Integer servings,
        // servings x batchRatio, rounded down to 1 decimal; null when either is unknown.
        BigDecimal possibleServings,
        List<IngredientCheck> ingredients,
        // VEGETARIAN only when every ingredient is tagged VEGETARIAN; NON_VEGETARIAN when one is; else UNKNOWN.
        VegetarianStatus vegetarianStatus
) {
    public RecipeSuggestionItem(UUID recipeId, String title, int matchedIngredientCount, int totalIngredientCount,
                                double coverage, List<String> matchedIngredients, List<String> missingIngredients,
                                List<AllergenResponse> allergens, List<AllergenResponse> myAllergenWarnings,
                                double fulfillment, BigDecimal batchRatio, Integer servings,
                                BigDecimal possibleServings, List<IngredientCheck> ingredients) {
        this(recipeId, title, matchedIngredientCount, totalIngredientCount, coverage, matchedIngredients,
                missingIngredients, allergens, myAllergenWarnings, fulfillment, batchRatio, servings,
                possibleServings, ingredients, null);
    }


    public enum Status {
        ENOUGH,
        NOT_ENOUGH,
        // The customer has it but sent no amount, the recipe has no amount, or the units cannot be compared.
        UNKNOWN_QUANTITY,
        MISSING
    }

    /**
     * One ingredient of the recipe. Quantities are in the recipe's unit (unitId/unitName);
     * availableQuantity and shortageQuantity are null unless the amounts could be compared.
     */
    public record IngredientCheck(
            UUID ingredientId,
            String ingredientName,
            Status status,
            BigDecimal requiredQuantity,
            BigDecimal availableQuantity,
            BigDecimal shortageQuantity,
            UUID unitId,
            String unitName
    ) {
    }
}
