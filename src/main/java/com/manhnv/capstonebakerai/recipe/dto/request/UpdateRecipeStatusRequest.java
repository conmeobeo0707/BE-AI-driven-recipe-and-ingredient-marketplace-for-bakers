package com.manhnv.capstonebakerai.recipe.dto.request;

import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateRecipeStatusRequest(@NotNull RecipeStatus status) {
}
