package com.manhnv.capstonebakerai.recipe.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RecipeStepIngredientRequest {
    @NotNull
    private UUID recipeStepId;

    @NotNull
    private UUID recipeIngredientId;

    @NotNull
    @Positive(message = "quantity must be greater than 0")
    private BigDecimal quantity;

    private String note;
}
