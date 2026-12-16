package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyCause;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyType;

import java.math.BigDecimal;
import java.util.List;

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
        List<Discrepancy> discrepancies,
        SourceTally sourceTally
) {

    public static ExtractedRecipe notRecipe() {
        return new ExtractedRecipe(false, null, null, null, null, null, null, null,
                List.of(), List.of(), List.of(), List.of(), SourceTally.empty());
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

    public record ItemRef(String key, BigDecimal quantity) {
    }

    public record Discrepancy(
            ExtractionDiscrepancyType type,
            ExtractionDiscrepancyCause cause,
            String targetKey,
            BigDecimal statedValue,
            BigDecimal computedValue,
            String evidence,
            String message
    ) {
    }
}
