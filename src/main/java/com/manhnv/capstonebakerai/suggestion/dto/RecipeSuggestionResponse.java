package com.manhnv.capstonebakerai.suggestion.dto;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RecipeSuggestionResponse(
        List<SelectedIngredient> selectedIngredients,
        List<RecipeSuggestionItem> recipes,
        List<String> warnings,
        // The vegetarian mode actually applied (from the request, or the customer's diet when not sent).
        boolean vegetarianOnly
) {
    public RecipeSuggestionResponse(List<SelectedIngredient> selectedIngredients, List<RecipeSuggestionItem> recipes,
                                    List<String> warnings) {
        this(selectedIngredients, recipes, warnings, false);
    }


    public record SelectedIngredient(
            UUID ingredientId,
            String ingredientName,
            List<AllergenResponse> allergens,
            List<AllergenResponse> myAllergenWarnings,
            // The amount the customer sent; all null when none was sent.
            BigDecimal quantity,
            UUID unitId,
            String unitName,
            VegetarianStatus vegetarianStatus
    ) {
        public SelectedIngredient(UUID ingredientId, String ingredientName, List<AllergenResponse> allergens,
                                  List<AllergenResponse> myAllergenWarnings, BigDecimal quantity, UUID unitId,
                                  String unitName) {
            this(ingredientId, ingredientName, allergens, myAllergenWarnings, quantity, unitId, unitName, null);
        }
    }
}
