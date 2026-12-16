package com.manhnv.capstonebakerai.allergen.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record UpdateAllergenActiveRequest(
        @Schema(description = "true để bật, false để tắt chất gây dị ứng", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull
        Boolean active
) {
}
