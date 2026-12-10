package com.manhnv.capstonebakerai.recipe.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StepIngredientEmbeddedRequest {
    @Schema(description = "id của dòng recipe ingredient (RecipeResponse.ingredients[].id)")
    @NotNull(message = "recipeIngredientId is required")
    private UUID recipeIngredientId;
    @Schema(example = "100")
    @NotNull(message = "quantity is required")
    @Positive(message = "quantity must be greater than 0")
    private BigDecimal quantity;
    private String note;

    public StepIngredientEmbeddedRequest(UUID recipeIngredientId, BigDecimal quantity) {
        this(recipeIngredientId, quantity, null);
    }
}
