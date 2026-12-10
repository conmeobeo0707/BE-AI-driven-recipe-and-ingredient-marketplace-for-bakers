package com.manhnv.capstonebakerai.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

public record IngredientAliasResponse(
        UUID id,
        UUID ingredientId,
        String alias,
        String normalizedAlias,
        String languageCode,
        Instant createdAt
) {
}
