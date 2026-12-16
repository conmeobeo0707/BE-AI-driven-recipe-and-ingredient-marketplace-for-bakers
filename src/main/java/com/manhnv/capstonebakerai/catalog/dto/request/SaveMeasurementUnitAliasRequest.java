package com.manhnv.capstonebakerai.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveMeasurementUnitAliasRequest(@NotBlank @Size(max = 50) String alias) {
}
