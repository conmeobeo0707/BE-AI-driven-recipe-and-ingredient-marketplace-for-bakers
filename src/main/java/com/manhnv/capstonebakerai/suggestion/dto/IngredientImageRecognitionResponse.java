package com.manhnv.capstonebakerai.suggestion.dto;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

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
            List<AllergenResponse> myAllergenWarnings
    ) {
    }
}
