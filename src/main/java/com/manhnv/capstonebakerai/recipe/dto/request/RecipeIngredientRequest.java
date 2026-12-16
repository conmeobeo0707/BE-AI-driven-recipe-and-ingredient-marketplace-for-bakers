package com.manhnv.capstonebakerai.recipe.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class RecipeIngredientRequest {
 @NotNull private UUID recipeId;
 @NotNull private UUID ingredientId;
 @NotNull @Positive(message = "quantity must be greater than 0") private BigDecimal quantity;
 @Schema(nullable = true, description = "id đơn vị PUBLISHED từ /api/v1/units; bỏ trống khi không có đơn vị")
 private UUID unitId;
 private String note;
}
