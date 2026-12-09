package com.manhnv.capstonebakerai.catalog.dto.response;

import java.util.UUID;

public record IngredientCandidate(
        UUID ingredientId,
        String ingredientName,
        String matchedName,
        double similarity,
        MatchType matchType
) {
    public enum MatchType {
        EXACT, PARTIAL, FUZZY
    }
}
