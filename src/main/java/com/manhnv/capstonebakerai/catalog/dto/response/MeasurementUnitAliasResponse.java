package com.manhnv.capstonebakerai.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

public record MeasurementUnitAliasResponse(UUID id, UUID unitId, String alias, String normalizedAlias, Instant createdAt) {
}
