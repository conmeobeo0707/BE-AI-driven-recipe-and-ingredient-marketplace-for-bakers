package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;

import java.math.BigDecimal;
import java.util.List;

/** {@code quality} refers to ingredients by key; it is null when the video is not a baking recipe. */
public record ExtractedRecipe(
        boolean isBakingRecipe,
        String categoryName,
        String title,
        String description,
        DifficultyEnum difficulty,
        Integer prepTimeMinutes,
        Integer cookTimeMinutes,
        Integer servings,
        List<Tool> tools,
        List<Ingredient> ingredients,
        List<Step> steps,
        RecipeQualityResponse quality
) {

    public static ExtractedRecipe notRecipe() {
        return new ExtractedRecipe(false, null, null, null, null, null, null, null,
                List.of(), List.of(), List.of(), null);
    }

    /** False when a recipe misses its title, its ingredients or its steps, so it is not worth saving. */
    public boolean isUsable() {
        return title != null && !ingredients.isEmpty() && !steps.isEmpty();
    }

    public record Tool(String key, String name, BigDecimal quantity, String note) {
    }

    public record Ingredient(String key, String name, String unit, BigDecimal quantity, String note) {
    }

    public record Step(
            Integer stepNumber,
            String instruction,
            Integer durationMinutes,
            String notes,
            RecipeStepType recipeStepType,
            List<ItemRef> tools,
            List<ItemRef> ingredients
    ) {
    }

    /** The quantity is in the unit of the top-level item; an amount that cannot be converted goes into the note. */
    public record ItemRef(String key, BigDecimal quantity, String note) {
    }
}
