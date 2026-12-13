package com.manhnv.capstonebakerai.videoextraction.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RawExtractedRecipe(
        @JsonProperty("isBakingRecipe") Boolean isBakingRecipe,
        String categoryName,
        String title,
        String description,
        String difficulty,
        Integer statedPrepTimeMinutes,
        String statedPrepTimeEvidence,
        Integer statedCookTimeMinutes,
        String statedCookTimeEvidence,
        Integer statedTotalTimeMinutes,
        String statedTotalTimeEvidence,
        Integer servings,
        List<Tool> tools,
        List<Ingredient> ingredients,
        List<Step> steps
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tool(String key, String name, BigDecimal quantity, String note) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ingredient(String key, String name, String unit, BigDecimal quantity,
                             String quantitySource, String evidence, String note) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Step(
            Integer stepNumber,
            String instruction,
            Integer durationMinutes,
            String durationSource,
            String durationEvidence,
            String notes,
            String recipeStepType,
            List<ToolRef> tools,
            List<IngredientRef> ingredients
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolRef(String key, BigDecimal quantity) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IngredientRef(String key, BigDecimal quantity, String quantitySource, String evidence) {
    }
}
