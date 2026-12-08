package com.manhnv.capstonebakerai.recipe.suggestion.dto;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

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
        List<AllergenResponse> myAllergenWarnings
) {
}
