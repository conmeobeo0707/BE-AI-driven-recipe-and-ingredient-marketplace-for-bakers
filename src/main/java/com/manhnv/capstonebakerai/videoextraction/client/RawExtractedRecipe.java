package com.manhnv.capstonebakerai.videoextraction.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Gemini's answer as it comes. Every {@code *Source} string is STATED (said, shown as text or counted in the video)
 * or ESTIMATED.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RawExtractedRecipe(
        Boolean hasPicture,
        Boolean hasSpeech,
        @JsonProperty("isBakingRecipe") Boolean isBakingRecipe,
        String categoryName,
        String title,
        String description,
        String difficulty,
        Integer statedPrepTimeMinutes,
        Integer statedCookTimeMinutes,
        Integer statedTotalTimeMinutes,
        Integer servings,
        String servingsSource,
        List<Evidence> servingsEvidence,
        List<Tool> tools,
        List<Ingredient> ingredients,
        List<Step> steps
) {

    /**
     * This answer without evidence from a channel the video does not have. Models sometimes claim to have seen a
     * step in a video with a black picture, while they answer hasPicture and hasSpeech correctly.
     */
    public RawExtractedRecipe withoutImpossibleEvidence() {
        Set<String> impossible = new HashSet<>();
        if (Boolean.FALSE.equals(hasPicture)) {
            impossible.addAll(List.of("VISUAL", "ON_SCREEN_TEXT"));
        }
        if (Boolean.FALSE.equals(hasSpeech)) {
            impossible.add("SPEECH");
        }
        if (impossible.isEmpty()) {
            return this;
        }
        return new RawExtractedRecipe(hasPicture, hasSpeech, isBakingRecipe, categoryName, title, description,
                difficulty, statedPrepTimeMinutes, statedCookTimeMinutes, statedTotalTimeMinutes, servings,
                servingsSource, keep(servingsEvidence, impossible), tools,
                ingredients == null ? null : ingredients.stream().map(item -> item == null ? null
                        : new Ingredient(item.key(), item.name(), item.unit(), item.quantity(), item.quantitySource(),
                        keep(item.quantityEvidence(), impossible), item.note())).toList(),
                steps == null ? null : steps.stream().map(step -> step == null ? null
                        : step.without(impossible)).toList());
    }

    private static List<Evidence> keep(List<Evidence> evidence, Set<String> impossible) {
        return evidence == null ? null : evidence.stream()
                .filter(item -> item != null && !impossible.contains(item.channel()))
                .toList();
    }

    /** One moment of the video: channel is SPEECH, ON_SCREEN_TEXT or VISUAL, at is mm:ss. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Evidence(String channel, String at, String text) {
    }

    /** The part of the video a step comes from. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InstructionSource(List<String> channels, String from, String to) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tool(String key, String name, BigDecimal quantity, String note) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ingredient(String key, String name, String unit, BigDecimal quantity,
                             String quantitySource, List<Evidence> quantityEvidence, String note) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Step(
            Integer stepNumber,
            String instruction,
            InstructionSource instructionSource,
            Integer durationMinutes,
            String durationSource,
            List<Evidence> durationEvidence,
            String notes,
            String recipeStepType,
            List<ToolRef> tools,
            List<IngredientRef> ingredients
    ) {
        private Step without(Set<String> impossible) {
            InstructionSource source = instructionSource == null || instructionSource.channels() == null
                    ? instructionSource
                    : new InstructionSource(instructionSource.channels().stream()
                            .filter(channel -> channel != null && !impossible.contains(channel)).toList(),
                            instructionSource.from(), instructionSource.to());
            return new Step(stepNumber, instruction, source, durationMinutes, durationSource,
                    keep(durationEvidence, impossible), notes, recipeStepType, tools,
                    ingredients == null ? null : ingredients.stream().map(ref -> ref == null ? null
                            : new IngredientRef(ref.key(), ref.quantity(), ref.unit(), ref.quantitySource(),
                            keep(ref.quantityEvidence(), impossible))).toList());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ToolRef(String key, BigDecimal quantity) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IngredientRef(String key, BigDecimal quantity, String unit,
                                String quantitySource, List<Evidence> quantityEvidence) {
    }
}
