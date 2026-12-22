package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceField;
import com.manhnv.capstonebakerai.videoextraction.enums.QualityWarningType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class ExtractedRecipeSanitizer {

    static final int MAX_NOTE = 500;

    private static final int MAX_TITLE = 255;
    private static final int MAX_DESCRIPTION = 255;
    private static final int MAX_NAME = 150;
    private static final int MAX_UNIT = 50;
    private static final int MAX_KEY = 20;
    private static final int MAX_ITEMS = 100;

    private final IngredientAmountReconciler amounts;

    public ExtractedRecipe sanitize(RawExtractedRecipe answer) {
        if (answer == null || !Boolean.TRUE.equals(answer.isBakingRecipe())) {
            return ExtractedRecipe.notRecipe();
        }
        RawExtractedRecipe raw = answer.withoutImpossibleEvidence();
        RecipeQualityCollector quality = new RecipeQualityCollector();

        Integer servings = raw.servings() != null && raw.servings() >= 1 ? raw.servings() : null;
        if (servings == null) {
            quality.missing();
        } else {
            List<RecipeQualityResponse.Evidence> evidence = EvidenceCleaner.clean(raw.servingsEvidence());
            quality.source(QualitySourceField.SERVINGS, null, null,
                    isStated(raw.servingsSource()) && !evidence.isEmpty(), evidence);
        }

        Map<String, String> toolKeys = new HashMap<>();
        List<ExtractedRecipe.Tool> tools = tools(raw.tools(), toolKeys);
        Map<String, String> ingredientKeys = new HashMap<>();
        List<IngredientAmountReconciler.Row> rows = ingredientRows(raw.ingredients(), ingredientKeys);

        List<RawExtractedRecipe.Step> rawSteps = nullToEmpty(raw.steps()).stream()
                .filter(step -> step != null && clean(step.instruction(), Integer.MAX_VALUE) != null)
                .sorted(Comparator.comparing(RawExtractedRecipe.Step::stepNumber,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(MAX_ITEMS)
                .toList();
        IngredientAmountReconciler.Result ingredients = amounts.reconcile(rows,
                rawSteps.stream().map(step -> ingredientUses(step.ingredients(), ingredientKeys)).toList(), quality);

        List<ExtractedRecipe.Step> steps = new ArrayList<>();
        List<Integer> estimatedDurations = new ArrayList<>();
        for (int i = 0; i < rawSteps.size(); i++) {
            RawExtractedRecipe.Step step = rawSteps.get(i);
            int number = i + 1;
            Integer duration = nonNegativeOrNull(step.durationMinutes());
            steps.add(new ExtractedRecipe.Step(
                    number,
                    clean(step.instruction(), Integer.MAX_VALUE),
                    duration,
                    clean(step.notes(), Integer.MAX_VALUE),
                    parseEnum(RecipeStepType.class, step.recipeStepType(), RecipeStepType.COOKING),
                    toolRefs(step.tools(), toolKeys),
                    List.copyOf(ingredients.refs().get(i))));
            addInstructionSource(number, step.instructionSource(), quality);
            if (duration == null) {
                quality.missing();
                continue;
            }
            // How long a step takes on screen says nothing about how long it really takes.
            List<RecipeQualityResponse.Evidence> evidence = EvidenceCleaner.clean(step.durationEvidence());
            boolean stated = isStated(step.durationSource()) && !evidence.isEmpty() && !EvidenceCleaner.onlySeen(evidence);
            quality.source(QualitySourceField.STEP_DURATION, null, number, stated, evidence);
            if (!stated) {
                estimatedDurations.add(number);
            }
        }

        Integer prepTime = recipeTime(steps, RecipeStepType.PREPARATION, raw.statedPrepTimeMinutes());
        Integer cookTime = recipeTime(steps, RecipeStepType.COOKING, raw.statedCookTimeMinutes());
        addTimeWarnings(raw, steps, estimatedDurations, prepTime, cookTime, quality);

        return new ExtractedRecipe(
                true,
                clean(raw.categoryName(), MAX_TITLE),
                clean(raw.title(), MAX_TITLE),
                clean(raw.description(), MAX_DESCRIPTION),
                parseEnum(DifficultyEnum.class, raw.difficulty(), null),
                prepTime,
                cookTime,
                servings,
                tools,
                ingredients.ingredients(),
                List.copyOf(steps),
                quality.build());
    }

    private static List<ExtractedRecipe.Tool> tools(List<RawExtractedRecipe.Tool> rawTools, Map<String, String> keyMap) {
        List<ExtractedRecipe.Tool> tools = new ArrayList<>();
        Set<String> usedKeys = new HashSet<>();
        for (RawExtractedRecipe.Tool tool : nullToEmpty(rawTools)) {
            String name = tool == null ? null : clean(tool.name(), MAX_NAME);
            if (name != null && tools.size() < MAX_ITEMS) {
                tools.add(new ExtractedRecipe.Tool(assignKey(tool.key(), "t", usedKeys, keyMap), name,
                        positiveOrNull(tool.quantity()), clean(tool.note(), MAX_NOTE)));
            }
        }
        return List.copyOf(tools);
    }

    private List<IngredientAmountReconciler.Row> ingredientRows(List<RawExtractedRecipe.Ingredient> rawIngredients,
                                                                Map<String, String> keyMap) {
        List<IngredientAmountReconciler.Row> rows = new ArrayList<>();
        Set<String> usedKeys = new HashSet<>();
        for (RawExtractedRecipe.Ingredient item : nullToEmpty(rawIngredients)) {
            String name = item == null ? null : clean(item.name(), MAX_NAME);
            if (name != null && rows.size() < MAX_ITEMS) {
                String unit = clean(item.unit(), MAX_UNIT);
                rows.add(new IngredientAmountReconciler.Row(assignKey(item.key(), "i", usedKeys, keyMap), name, unit,
                        amounts.amount(item.quantity(), unit, item.quantitySource(), item.quantityEvidence()),
                        clean(item.note(), MAX_NOTE)));
            }
        }
        return rows;
    }

    private List<IngredientAmountReconciler.Use> ingredientUses(List<RawExtractedRecipe.IngredientRef> rawRefs,
                                                                Map<String, String> keyMap) {
        List<IngredientAmountReconciler.Use> uses = new ArrayList<>();
        for (RawExtractedRecipe.IngredientRef ref : nullToEmpty(rawRefs)) {
            String key = ref == null ? null : keyMap.get(clean(ref.key(), MAX_KEY));
            if (key != null) {
                uses.add(new IngredientAmountReconciler.Use(key, amounts.amount(ref.quantity(),
                        clean(ref.unit(), MAX_UNIT), ref.quantitySource(), ref.quantityEvidence())));
            }
        }
        return uses;
    }

    // The first reference to a tool in a step wins.
    private static List<ExtractedRecipe.ItemRef> toolRefs(List<RawExtractedRecipe.ToolRef> rawRefs,
                                                          Map<String, String> keyMap) {
        Map<String, ExtractedRecipe.ItemRef> refs = new LinkedHashMap<>();
        for (RawExtractedRecipe.ToolRef ref : nullToEmpty(rawRefs)) {
            String key = ref == null ? null : keyMap.get(clean(ref.key(), MAX_KEY));
            if (key != null) {
                refs.putIfAbsent(key, new ExtractedRecipe.ItemRef(key, positiveOrNull(ref.quantity()), null));
            }
        }
        return List.copyOf(refs.values());
    }

    private static void addInstructionSource(int step, RawExtractedRecipe.InstructionSource source,
                                             RecipeQualityCollector quality) {
        String from = source == null ? null : EvidenceCleaner.time(source.from());
        quality.instruction(step, source == null ? List.of() : EvidenceCleaner.channels(source.channels()), from,
                source == null ? null : EvidenceCleaner.end(from, source.to()));
    }

    // The steps added up when all of them have a duration, otherwise the video's own figure.
    private static Integer recipeTime(List<ExtractedRecipe.Step> steps, RecipeStepType type, Integer stated) {
        List<ExtractedRecipe.Step> ofType = steps.stream().filter(step -> step.recipeStepType() == type).toList();
        boolean complete = !ofType.isEmpty() && ofType.stream().allMatch(step -> step.durationMinutes() != null);
        if (complete) {
            return sum(ofType);
        }
        return nonNegativeOrNull(stated);
    }

    private static void addTimeWarnings(RawExtractedRecipe raw, List<ExtractedRecipe.Step> steps,
                                        List<Integer> estimated, Integer prepTime, Integer cookTime,
                                        RecipeQualityCollector quality) {
        List<ExtractedRecipe.Step> unknown = steps.stream().filter(step -> step.durationMinutes() == null).toList();
        if (!unknown.isEmpty()) {
            List<String> notSaved = new ArrayList<>();
            if (prepTime == null && unknown.stream().anyMatch(step -> step.recipeStepType() == RecipeStepType.PREPARATION)) {
                notSaved.add("chuẩn bị");
            }
            if (cookTime == null && unknown.stream().anyMatch(step -> step.recipeStepType() == RecipeStepType.COOKING)) {
                notSaved.add("nấu");
            }
            List<Integer> numbers = unknown.stream().map(ExtractedRecipe.Step::stepNumber).toList();
            quality.warn(QualityWarningType.MISSING, null, numbers,
                    "Video không nói thời gian của " + IngredientAmountReconciler.stepList(numbers)
                            + (notSaved.isEmpty() ? "."
                            : " nên chưa có thời gian " + String.join(" và ", notSaved) + "."));
        }
        if (!estimated.isEmpty()) {
            quality.warn(QualityWarningType.ESTIMATED, null, estimated,
                    "Thời gian của " + IngredientAmountReconciler.stepList(estimated) + " là do AI ước lượng.");
        }
        Integer stated = nonNegativeOrNull(raw.statedTotalTimeMinutes());
        if (stated != null && !steps.isEmpty() && unknown.isEmpty() && sum(steps) != stated) {
            quality.warn(QualityWarningType.MISMATCH, null, List.of(), "Video nói tổng thời gian " + stated
                    + " phút nhưng các bước cộng lại " + sum(steps) + " phút. Đã lưu theo các bước, hãy kiểm tra lại.");
        }
    }

    private static int sum(List<ExtractedRecipe.Step> steps) {
        return steps.stream().mapToInt(ExtractedRecipe.Step::durationMinutes).sum();
    }

    static boolean isStated(String source) {
        return source != null && "STATED".equalsIgnoreCase(source.strip());
    }

    private static String assignKey(String rawKey, String prefix, Set<String> usedKeys, Map<String, String> keyMap) {
        String cleaned = clean(rawKey, MAX_KEY);
        String key = cleaned;
        if (key == null || usedKeys.contains(key)) {
            int index = usedKeys.size() + 1;
            while (usedKeys.contains(prefix + index)) {
                index++;
            }
            key = prefix + index;
        }
        usedKeys.add(key);
        if (cleaned != null) {
            keyMap.putIfAbsent(cleaned, key);
        }
        return key;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String value, E fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return fallback;
        }
    }

    private static BigDecimal positiveOrNull(BigDecimal value) {
        return value != null && value.signum() > 0 ? value : null;
    }

    private static Integer nonNegativeOrNull(Integer value) {
        return value != null && value >= 0 ? value : null;
    }

    static String clean(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        int end = maxLength;
        if (Character.isHighSurrogate(trimmed.charAt(end - 1))) {
            end--;
        }
        return trimmed.substring(0, end).strip();
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
