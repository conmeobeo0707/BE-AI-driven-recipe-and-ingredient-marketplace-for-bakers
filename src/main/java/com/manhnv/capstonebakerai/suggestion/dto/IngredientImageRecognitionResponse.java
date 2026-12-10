package com.manhnv.capstonebakerai.suggestion.dto;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientCandidate;

public record IngredientImageRecognitionResponse(
        int remainingDailyQuota,
        int pointsCharged,
        int pointsBalance,
        List<Item> ingredients
) {

    public record Item(
            String observedName,
            String vietnameseName,
            boolean uncertain,
            boolean matched,
            UUID ingredientId,
            String ingredientName,
            List<IngredientCandidate> candidates,
            // Only for matched items: allergens of the ingredient and the part the customer declared.
            List<AllergenResponse> allergens,
            List<AllergenResponse> myAllergenWarnings,
            // Amount the model counted or read on a label; all null when it could not tell.
            // unitId/unitName are null when the unit did not match the catalog: quantityText keeps the raw words.
            BigDecimal quantity,
            UUID unitId,
            String unitName,
            String quantityText,
            // Only for matched items: the ingredient's tag (null for unmatched ones), and true when the
            // customer's diet is vegetarian and the ingredient is NON_VEGETARIAN (warning only).
            VegetarianStatus vegetarianStatus,
            boolean notVegetarianWarning
    ) {
        public Item(String observedName, String vietnameseName, boolean uncertain, boolean matched, UUID ingredientId,
                    String ingredientName, List<IngredientCandidate> candidates, List<AllergenResponse> allergens,
                    List<AllergenResponse> myAllergenWarnings, BigDecimal quantity, UUID unitId, String unitName,
                    String quantityText) {
            this(observedName, vietnameseName, uncertain, matched, ingredientId, ingredientName, candidates, allergens,
                    myAllergenWarnings, quantity, unitId, unitName, quantityText, null, false);
        }
    }
}
