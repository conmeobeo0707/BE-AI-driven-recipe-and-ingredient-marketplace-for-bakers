package com.manhnv.capstonebakerai.videoextraction.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

/**
 * Gemini's answer as it comes. Every {@code *Source} is STATED (said, shown as text or seen in the video) or ESTIMATED,
 * and every {@code *Evidence} is "mm:ss - words said, text shown or what is seen".
 */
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
        List<Step> steps,
        String titleSource,
        String titleEvidence,
        String categorySource,
        String categoryEvidence,
        String difficultySource,
        String difficultyEvidence,
        String servingsSource,
        String servingsEvidence
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tool(String key, String name, BigDecimal quantity, String note,
                       String quantitySource, String quantityEvidence, String noteSource, String noteEvidence) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ingredient(String key, String name, String unit, BigDecimal quantity,
                             String quantitySource, String evidence, String note,
                             String noteSource, String noteEvidence) {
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
            List<IngredientRef> ingredients,
            String instructionSource,
            String instructionEvidence,
            String notesSource,
            String notesEvidence
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolRef(String key, BigDecimal quantity, String quantitySource, String evidence) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IngredientRef(String key, BigDecimal quantity, String quantitySource, String evidence) {
    }
}
