package com.manhnv.capstonebakerai.recipe.unit.dto;

import java.time.Instant;
import java.util.UUID;

public record MeasurementUnitAliasResponse(UUID id, UUID unitId, String alias, String normalizedAlias, Instant createdAt) {
}
