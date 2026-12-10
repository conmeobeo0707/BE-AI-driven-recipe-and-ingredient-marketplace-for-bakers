package com.manhnv.capstonebakerai.recipe.dto.request;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;
import java.math.BigDecimal;
import lombok.*;
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class RecipeToolRequest {
 @NotNull private UUID recipeId;
 @NotNull private UUID toolId;
 @NotNull @Positive(message = "quantity must be greater than 0") private BigDecimal quantity;
 private String note;
}
