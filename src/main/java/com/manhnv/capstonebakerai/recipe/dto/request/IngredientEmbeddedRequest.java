package com.manhnv.capstonebakerai.recipe.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;
import lombok.*;

import java.math.BigDecimal;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IngredientEmbeddedRequest {
    @NotNull(message = "ingredientId is required")
    private UUID ingredientId;
    @Schema(example = "2")
    @NotNull(message = "quantity is required")
    @Positive(message = "quantity must be greater than 0")
    private BigDecimal quantity;
    @Schema(nullable = true, description = "id đơn vị PUBLISHED từ /api/v1/units, chỉ dùng ở nguyên liệu của công thức; bỏ trống khi không có đơn vị")
    private UUID unitId;
    @Schema(example = "đập nhuyễn", nullable = true, description = "Ghi chú cho nguyên liệu của công thức; bỏ qua ở nguyên liệu của từng bước")
    private String note;

    public IngredientEmbeddedRequest(UUID ingredientId, BigDecimal quantity) {
        this(ingredientId, quantity, null, null);
    }
}
