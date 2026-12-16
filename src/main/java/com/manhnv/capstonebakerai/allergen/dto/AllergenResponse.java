package com.manhnv.capstonebakerai.allergen.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Thông tin một chất gây dị ứng.")
public record AllergenResponse(
        @Schema(description = "UUID chất gây dị ứng")
        UUID id,
        @Schema(description = "Tên chất gây dị ứng", example = "Gluten")
        String name,
        @Schema(description = "Mô tả; null nếu không có", nullable = true)
        String description,
        @Schema(description = "Chất có được hiển thị và cho Customer chọn không")
        boolean active
) {
}
