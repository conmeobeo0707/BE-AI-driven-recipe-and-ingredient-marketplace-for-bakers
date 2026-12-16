package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyCause;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyType;
import com.manhnv.capstonebakerai.videoextraction.enums.InfoSource;
import com.manhnv.capstonebakerai.videoextraction.enums.SourceStatsLeaf;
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
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Component
public class ExtractedRecipeSanitizer {

    private static final int MAX_TITLE = 255;
    private static final int MAX_DESCRIPTION = 255;
    private static final int MAX_NAME = 150;
    private static final int MAX_UNIT = 50;
    private static final int MAX_NOTE = 500;
    private static final int MAX_EVIDENCE = 200;
    private static final int MAX_ITEMS = 100;

    private static final String VIDEO_CAUSE_TEXT = " Video tự đưa ra các con số không khớp nhau.";
    private static final String AI_CAUSE_TEXT = " Có con số do AI ước lượng hoặc quy đổi nên có thể AI sai.";

    public ExtractedRecipe sanitize(RawExtractedRecipe raw) {
        if (raw == null || !Boolean.TRUE.equals(raw.isBakingRecipe())) {
            return ExtractedRecipe.notRecipe();
        }

        SourceTally.Builder tally = new SourceTally.Builder();

        Map<String, String> toolKeys = new HashMap<>();
        List<ExtractedRecipe.Tool> tools = new ArrayList<>();
        Set<String> usedToolKeys = new HashSet<>();
        for (RawExtractedRecipe.Tool tool : nullToEmpty(raw.tools())) {
            String name = tool == null ? null : clean(tool.name(), MAX_NAME);
            if (name == null || tools.size() >= MAX_ITEMS) {
                continue;
            }
            String key = assignKey(tool.key(), "t", usedToolKeys, toolKeys);
            BigDecimal quantity = positiveOrNull(tool.quantity());
            String note = clean(tool.note(), MAX_NOTE);
            tools.add(new ExtractedRecipe.Tool(key, name, quantity, note));
            tally.add(SourceStatsLeaf.TOOL_QUANTITY,
                    classify(quantity != null, tool.quantitySource(), tool.quantityEvidence()));
            if (note != null) {
                tally.add(SourceStatsLeaf.TOOL_NOTE, classify(true, tool.noteSource(), tool.noteEvidence()));
            }
        }

        Map<String, String> ingredientKeys = new HashMap<>();
        List<IngredientDraft> ingredients = new ArrayList<>();
        Set<String> usedIngredientKeys = new HashSet<>();
        for (RawExtractedRecipe.Ingredient ingredient : nullToEmpty(raw.ingredients())) {
            String name = ingredient == null ? null : clean(ingredient.name(), MAX_NAME);
            if (name == null || ingredients.size() >= MAX_ITEMS) {
                continue;
            }
            String key = assignKey(ingredient.key(), "i", usedIngredientKeys, ingredientKeys);
            BigDecimal quantity = positiveOrNull(ingredient.quantity());
            String note = clean(ingredient.note(), MAX_NOTE);
            ingredients.add(new IngredientDraft(
                    new ExtractedRecipe.Ingredient(key, name, clean(ingredient.unit(), MAX_UNIT), quantity, note),
                    quantity != null && isStated(ingredient.quantitySource()),
                    quantity == null ? null : clean(ingredient.evidence(), MAX_EVIDENCE)));
            if (note != null) {
                tally.add(SourceStatsLeaf.INGREDIENT_NOTE,
                        classify(true, ingredient.noteSource(), ingredient.noteEvidence()));
            }
        }

        List<RawExtractedRecipe.Step> rawSteps = nullToEmpty(raw.steps()).stream()
                .filter(step -> step != null && clean(step.instruction(), Integer.MAX_VALUE) != null)
                .sorted(Comparator.comparing(RawExtractedRecipe.Step::stepNumber,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(MAX_ITEMS)
                .toList();

        List<StepDraft> steps = new ArrayList<>();
        for (RawExtractedRecipe.Step step : rawSteps) {
            Integer duration = nonNegativeOrNull(step.durationMinutes());
            Map<String, UseInfo> uses = ingredientUses(step.ingredients(), ingredientKeys);
            Map<String, RawExtractedRecipe.ToolRef> toolUses = toolUses(step.tools(), toolKeys);
            String notes = clean(step.notes(), Integer.MAX_VALUE);
            steps.add(new StepDraft(
                    new ExtractedRecipe.Step(
                            steps.size() + 1,
                            clean(step.instruction(), Integer.MAX_VALUE),
                            duration,
                            notes,
                            parseEnum(RecipeStepType.class, step.recipeStepType(), RecipeStepType.COOKING),
                            toolUses.entrySet().stream()
                                    .map(entry -> new ExtractedRecipe.ItemRef(entry.getKey(),
                                            positiveOrNull(entry.getValue().quantity())))
                                    .toList(),
                            uses.entrySet().stream()
                                    .map(entry -> new ExtractedRecipe.ItemRef(entry.getKey(), entry.getValue().quantity()))
                                    .toList()),
                    duration != null && isStated(step.durationSource()),
                    duration == null ? null : clean(step.durationEvidence(), MAX_EVIDENCE),
                    uses));

            tally.add(SourceStatsLeaf.STEP_INSTRUCTION,
                    classify(true, step.instructionSource(), step.instructionEvidence()));
            tally.add(SourceStatsLeaf.STEP_DURATION,
                    classify(duration != null, step.durationSource(), step.durationEvidence()));
            if (notes != null) {
                tally.add(SourceStatsLeaf.STEP_NOTES, classify(true, step.notesSource(), step.notesEvidence()));
            }
            for (RawExtractedRecipe.ToolRef ref : toolUses.values()) {
                tally.add(SourceStatsLeaf.STEP_TOOL_QUANTITY,
                        classify(positiveOrNull(ref.quantity()) != null, ref.quantitySource(), ref.evidence()));
            }
        }
        tallyStepIngredients(steps, tally);

        List<ExtractedRecipe.Discrepancy> discrepancies = new ArrayList<>();
        List<ExtractedRecipe.Ingredient> finalIngredients = ingredients.stream()
                .map(ingredient -> reconcileIngredient(ingredient, steps, discrepancies))
                .toList();
        for (int i = 0; i < ingredients.size(); i++) {
            tally.add(SourceStatsLeaf.INGREDIENT_QUANTITY,
                    ingredientTotalSource(ingredients.get(i), finalIngredients.get(i).quantity()));
        }

        Integer prepTime;
        Integer cookTime;
        if (steps.isEmpty()) {
            prepTime = nonNegativeOrNull(raw.statedPrepTimeMinutes());
            cookTime = nonNegativeOrNull(raw.statedCookTimeMinutes());
        } else {
            prepTime = sumDurations(steps, step -> step.recipeStepType() == RecipeStepType.PREPARATION);
            cookTime = sumDurations(steps, step -> step.recipeStepType() == RecipeStepType.COOKING);
            reconcileTimes(raw, steps, discrepancies);
        }
        tallyRecipeTimes(raw, steps, tally);

        String categoryName = clean(raw.categoryName(), MAX_TITLE);
        String title = clean(raw.title(), MAX_TITLE);
        DifficultyEnum difficulty = parseEnum(DifficultyEnum.class, raw.difficulty(), null);
        Integer servings = raw.servings() != null && raw.servings() >= 1 ? raw.servings() : null;
        tally.add(SourceStatsLeaf.TITLE, classify(title != null, raw.titleSource(), raw.titleEvidence()));
        tally.add(SourceStatsLeaf.CATEGORY_NAME,
                classify(categoryName != null, raw.categorySource(), raw.categoryEvidence()));
        tally.add(SourceStatsLeaf.DIFFICULTY,
                classify(difficulty != null, raw.difficultySource(), raw.difficultyEvidence()));
        tally.add(SourceStatsLeaf.SERVINGS,
                classify(servings != null, raw.servingsSource(), raw.servingsEvidence()));

        return new ExtractedRecipe(
                true,
                categoryName,
                title,
                clean(raw.description(), MAX_DESCRIPTION),
                difficulty,
                prepTime,
                cookTime,
                servings,
                List.copyOf(tools),
                finalIngredients,
                steps.stream().map(StepDraft::step).toList(),
                List.copyOf(discrepancies),
                tally.build());
    }

    private static ExtractedRecipe.Ingredient reconcileIngredient(IngredientDraft draft, List<StepDraft> steps,
                                                                  List<ExtractedRecipe.Discrepancy> discrepancies) {
        ExtractedRecipe.Ingredient ingredient = draft.ingredient();
        List<StepUse> uses = steps.stream()
                .filter(step -> step.uses().containsKey(ingredient.key()))
                .map(step -> new StepUse(step.step().stepNumber(), step.uses().get(ingredient.key())))
                .toList();
        if (uses.isEmpty() || (uses.size() == 1 && uses.getFirst().info().quantity() == null)) {
            return ingredient;
        }

        BigDecimal total = ingredient.quantity();
        List<StepUse> known = uses.stream().filter(use -> use.info().quantity() != null).toList();
        BigDecimal sum = known.isEmpty() ? null : known.stream()
                .map(use -> use.info().quantity())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String unit = ingredient.unit() == null ? "" : " " + ingredient.unit();

        List<Integer> missing = uses.stream()
                .filter(use -> use.info().quantity() == null)
                .map(StepUse::stepNumber)
                .toList();
        if (!missing.isEmpty()) {
            discrepancies.add(new ExtractedRecipe.Discrepancy(
                    ExtractionDiscrepancyType.MISSING_DATA, null, ingredient.key(), total, sum, null,
                    ingredient.name() + ": " + stepList(missing)
                            + " không có lượng dùng trong video nên không đối chiếu được với tổng."));
            return withQuantity(ingredient, max(total, sum));
        }

        if (total == null) {
            return withQuantity(ingredient, sum);
        }
        if (total.compareTo(sum) == 0) {
            return ingredient;
        }

        boolean allStated = draft.stated() && uses.stream().allMatch(use -> use.info().stated());
        BigDecimal saved = max(total, sum);
        String breakdown = known.stream()
                .map(use -> "bước " + use.stepNumber() + ": " + format(use.info().quantity()))
                .collect(Collectors.joining(", "));
        String message = ingredient.name() + ": tổng " + format(total) + unit
                + " nhưng các bước cộng lại " + format(sum) + unit + " (" + breakdown + ")."
                + (allStated ? VIDEO_CAUSE_TEXT : AI_CAUSE_TEXT)
                + (saved.compareTo(total) == 0
                ? " Đã giữ tổng " + format(total) + unit + " như video."
                : " Đã lưu tổng " + format(saved) + unit + " để đủ cho các bước.");

        List<String> evidence = new ArrayList<>();
        if (draft.evidence() != null) {
            evidence.add("Tổng: " + draft.evidence());
        }
        uses.stream()
                .filter(use -> use.info().evidence() != null)
                .forEach(use -> evidence.add("Bước " + use.stepNumber() + ": " + use.info().evidence()));

        discrepancies.add(new ExtractedRecipe.Discrepancy(
                ExtractionDiscrepancyType.INGREDIENT_QUANTITY,
                allStated ? ExtractionDiscrepancyCause.VIDEO_INCONSISTENT : ExtractionDiscrepancyCause.AI_ESTIMATE,
                ingredient.key(), total, sum, joinEvidence(evidence), message));
        return withQuantity(ingredient, saved);
    }

    private static void reconcileTimes(RawExtractedRecipe raw, List<StepDraft> steps,
                                       List<ExtractedRecipe.Discrepancy> discrepancies) {
        List<Integer> missing = steps.stream()
                .filter(step -> step.step().durationMinutes() == null)
                .map(step -> step.step().stepNumber())
                .toList();
        if (!missing.isEmpty()) {
            discrepancies.add(new ExtractedRecipe.Discrepancy(
                    ExtractionDiscrepancyType.MISSING_DATA, null, null, null, null, null,
                    stepList(missing) + " không có thời gian trong video nên không đối chiếu được thời gian."));
        }

        compareTime(ExtractionDiscrepancyType.PREP_TIME, "Thời gian chuẩn bị", "các bước chuẩn bị",
                raw.statedPrepTimeMinutes(), raw.statedPrepTimeEvidence(),
                steps, step -> step.recipeStepType() == RecipeStepType.PREPARATION, discrepancies);
        compareTime(ExtractionDiscrepancyType.COOK_TIME, "Thời gian nấu", "các bước nấu",
                raw.statedCookTimeMinutes(), raw.statedCookTimeEvidence(),
                steps, step -> step.recipeStepType() == RecipeStepType.COOKING, discrepancies);
        compareTime(ExtractionDiscrepancyType.TOTAL_TIME, "Tổng thời gian", "tất cả các bước",
                raw.statedTotalTimeMinutes(), raw.statedTotalTimeEvidence(),
                steps, step -> true, discrepancies);
    }

    private static void compareTime(ExtractionDiscrepancyType type, String label, String stepsLabel,
                                    Integer statedRaw, String statedEvidence, List<StepDraft> allSteps,
                                    Predicate<ExtractedRecipe.Step> filter,
                                    List<ExtractedRecipe.Discrepancy> discrepancies) {
        Integer stated = nonNegativeOrNull(statedRaw);
        List<StepDraft> steps = allSteps.stream().filter(step -> filter.test(step.step())).toList();
        if (stated == null || steps.stream().anyMatch(step -> step.step().durationMinutes() == null)) {
            return;
        }
        int sum = steps.stream().mapToInt(step -> step.step().durationMinutes()).sum();
        if (sum == stated) {
            return;
        }

        boolean allStated = !steps.isEmpty() && steps.stream().allMatch(StepDraft::durationStated);
        String breakdown = steps.isEmpty() ? "không có bước nào" : steps.stream()
                .map(step -> "bước " + step.step().stepNumber() + ": " + step.step().durationMinutes())
                .collect(Collectors.joining(", "));
        String message = label + ": video ghi " + stated + " phút nhưng " + stepsLabel + " cộng lại "
                + sum + " phút (" + breakdown + ")."
                + (allStated ? VIDEO_CAUSE_TEXT : AI_CAUSE_TEXT)
                + " Đã lưu " + sum + " phút theo các bước.";

        List<String> evidence = new ArrayList<>();
        String cleanedStated = clean(statedEvidence, MAX_EVIDENCE);
        if (cleanedStated != null) {
            evidence.add("Video: " + cleanedStated);
        }
        steps.stream()
                .filter(step -> step.durationEvidence() != null)
                .forEach(step -> evidence.add("Bước " + step.step().stepNumber() + ": " + step.durationEvidence()));

        discrepancies.add(new ExtractedRecipe.Discrepancy(
                type,
                allStated ? ExtractionDiscrepancyCause.VIDEO_INCONSISTENT : ExtractionDiscrepancyCause.AI_ESTIMATE,
                null, BigDecimal.valueOf(stated), BigDecimal.valueOf(sum), joinEvidence(evidence), message));
    }

    private static Map<String, UseInfo> ingredientUses(List<RawExtractedRecipe.IngredientRef> rawRefs,
                                                       Map<String, String> keyMap) {
        Map<String, UseInfo> uses = new LinkedHashMap<>();
        for (RawExtractedRecipe.IngredientRef ref : nullToEmpty(rawRefs)) {
            String key = ref == null ? null : keyMap.get(clean(ref.key(), 20));
            if (key != null && !uses.containsKey(key)) {
                BigDecimal quantity = positiveOrNull(ref.quantity());
                uses.put(key, new UseInfo(quantity,
                        quantity != null && isStated(ref.quantitySource()),
                        quantity == null ? null : clean(ref.evidence(), MAX_EVIDENCE)));
            }
        }
        return uses;
    }

    // The first reference to a tool in a step wins, keyed by the tool's final key.
    private static Map<String, RawExtractedRecipe.ToolRef> toolUses(List<RawExtractedRecipe.ToolRef> rawRefs,
                                                                    Map<String, String> keyMap) {
        Map<String, RawExtractedRecipe.ToolRef> refs = new LinkedHashMap<>();
        for (RawExtractedRecipe.ToolRef ref : nullToEmpty(rawRefs)) {
            String key = ref == null ? null : keyMap.get(clean(ref.key(), 20));
            if (key != null) {
                refs.putIfAbsent(key, ref);
            }
        }
        return refs;
    }

    /** A value is STATED only when the source says so and there is evidence; otherwise it is ESTIMATED. */
    private static InfoSource classify(boolean hasValue, String source, String evidence) {
        if (!hasValue) {
            return InfoSource.MISSING;
        }
        return sourceOf(isStated(source), clean(evidence, MAX_EVIDENCE));
    }

    private static InfoSource sourceOf(boolean stated, String cleanedEvidence) {
        return stated && cleanedEvidence != null ? InfoSource.STATED : InfoSource.ESTIMATED;
    }

    // The saved total: as the video gave it, raised to cover the steps, taken from the steps, or unknown.
    private static InfoSource ingredientTotalSource(IngredientDraft draft, BigDecimal savedQuantity) {
        BigDecimal given = draft.ingredient().quantity();
        if (given != null) {
            return savedQuantity != null && savedQuantity.compareTo(given) == 0
                    ? sourceOf(draft.stated(), draft.evidence())
                    : InfoSource.DERIVED;
        }
        return savedQuantity != null ? InfoSource.DERIVED : InfoSource.MISSING;
    }

    // A null quantity for an ingredient used in a single step means the whole amount.
    private static void tallyStepIngredients(List<StepDraft> steps, SourceTally.Builder tally) {
        Map<String, Long> stepsUsing = steps.stream()
                .flatMap(step -> step.uses().keySet().stream())
                .collect(Collectors.groupingBy(key -> key, Collectors.counting()));
        for (StepDraft step : steps) {
            for (Map.Entry<String, UseInfo> use : step.uses().entrySet()) {
                UseInfo info = use.getValue();
                InfoSource source;
                if (info.quantity() != null) {
                    source = sourceOf(info.stated(), info.evidence());
                } else {
                    source = stepsUsing.get(use.getKey()) == 1 ? InfoSource.DERIVED : InfoSource.MISSING;
                }
                tally.add(SourceStatsLeaf.STEP_INGREDIENT_QUANTITY, source);
            }
        }
    }

    // Prep, cook and total time: one slot each.
    private static void tallyRecipeTimes(RawExtractedRecipe raw, List<StepDraft> steps, SourceTally.Builder tally) {
        tally.add(SourceStatsLeaf.RECIPE_TIMES, timeSource(raw.statedPrepTimeMinutes(), raw.statedPrepTimeEvidence(),
                steps, step -> step.recipeStepType() == RecipeStepType.PREPARATION));
        tally.add(SourceStatsLeaf.RECIPE_TIMES, timeSource(raw.statedCookTimeMinutes(), raw.statedCookTimeEvidence(),
                steps, step -> step.recipeStepType() == RecipeStepType.COOKING));
        tally.add(SourceStatsLeaf.RECIPE_TIMES, timeSource(raw.statedTotalTimeMinutes(), raw.statedTotalTimeEvidence(),
                steps, step -> true));
    }

    /**
     * With steps the saved time is the sum of the steps: STATED when the video gives the same figure,
     * DERIVED otherwise, MISSING when no step of that kind has a duration.
     * Without steps the video's figure is used as it is.
     */
    private static InfoSource timeSource(Integer statedRaw, String evidence, List<StepDraft> allSteps,
                                         Predicate<ExtractedRecipe.Step> filter) {
        Integer stated = nonNegativeOrNull(statedRaw);
        if (allSteps.isEmpty()) {
            return stated == null ? InfoSource.MISSING : sourceOf(true, clean(evidence, MAX_EVIDENCE));
        }
        Integer sum = sumDurations(allSteps, filter);
        if (sum == null) {
            return InfoSource.MISSING;
        }
        boolean complete = allSteps.stream()
                .map(StepDraft::step)
                .filter(filter)
                .allMatch(step -> step.durationMinutes() != null);
        if (stated != null && complete && sum.equals(stated)) {
            return sourceOf(true, clean(evidence, MAX_EVIDENCE));
        }
        return InfoSource.DERIVED;
    }

    private static ExtractedRecipe.Ingredient withQuantity(ExtractedRecipe.Ingredient ingredient, BigDecimal quantity) {
        if (Objects.equals(ingredient.quantity(), quantity)) {
            return ingredient;
        }
        return new ExtractedRecipe.Ingredient(ingredient.key(), ingredient.name(), ingredient.unit(), quantity,
                ingredient.note());
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.compareTo(b) >= 0 ? a : b;
    }

    private static String format(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String stepList(List<Integer> stepNumbers) {
        return "Bước " + stepNumbers.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    private static String joinEvidence(List<String> evidence) {
        return evidence.isEmpty() ? null : String.join("; ", evidence);
    }

    private static boolean isStated(String source) {
        return source != null && "STATED".equalsIgnoreCase(source.strip());
    }

    private static String assignKey(String rawKey, String prefix, Set<String> usedKeys, Map<String, String> keyMap) {
        String cleaned = clean(rawKey, 20);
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

    private static Integer sumDurations(List<StepDraft> steps, Predicate<ExtractedRecipe.Step> filter) {
        List<Integer> durations = steps.stream()
                .map(StepDraft::step)
                .filter(filter)
                .map(ExtractedRecipe.Step::durationMinutes)
                .filter(Objects::nonNull)
                .toList();
        return durations.isEmpty() ? null : durations.stream().mapToInt(Integer::intValue).sum();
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

    private static String clean(String value, int maxLength) {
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

    private record IngredientDraft(ExtractedRecipe.Ingredient ingredient, boolean stated, String evidence) {
    }

    private record UseInfo(BigDecimal quantity, boolean stated, String evidence) {
    }

    private record StepUse(int stepNumber, UseInfo info) {
    }

    private record StepDraft(ExtractedRecipe.Step step, boolean durationStated, String durationEvidence,
                             Map<String, UseInfo> uses) {
    }
}
