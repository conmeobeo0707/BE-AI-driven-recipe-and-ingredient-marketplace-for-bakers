package com.manhnv.capstonebakerai.suggestion.dto;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RecipeSuggestionResponse(
        List<SelectedIngredient> selectedIngredients,
        List<RecipeSuggestionItem> recipes,
        List<String> warnings
) {

    public record SelectedIngredient(
            UUID ingredientId,
            String ingredientName,
            List<AllergenResponse> allergens,
            List<AllergenResponse> myAllergenWarnings,
            // The amount the customer sent; all null when none was sent.
            BigDecimal quantity,
            UUID unitId,
            String unitName
    ) {
    }
}
