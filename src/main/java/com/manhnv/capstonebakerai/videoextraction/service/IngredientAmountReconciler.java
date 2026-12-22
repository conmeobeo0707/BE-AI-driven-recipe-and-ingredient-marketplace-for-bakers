package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceField;
import com.manhnv.capstonebakerai.videoextraction.enums.QualityWarningType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compares the total of every ingredient with the amounts its steps use, decides which total is saved and expresses
 * the step amounts in the unit of the ingredient.
 */
@Component
@RequiredArgsConstructor
public class IngredientAmountReconciler {

    // Same scale as the quantity columns of the recipe.
    private static final int QUANTITY_SCALE = 3;
    private static final Set<String> SPOON_WORDS =
            Set.of("muong", "thia", "tsp", "tbsp", "teaspoon", "teaspoons", "tablespoon", "tablespoons");

    private final UnitConverter unitConverter;
    private final IngredientNormalizer normalizer;

    /** An amount the video gives or the AI estimated. */
    record Amount(BigDecimal quantity, String unit, boolean stated, List<RecipeQualityResponse.Evidence> evidence) {
    }

    record Row(String key, String name, String unit, Amount total, String note) {
    }

    /** One reference of a step to an ingredient; the amount is null when the video does not give it. */
    record Use(String key, Amount amount) {
    }

    /** {@code refs} has one list per step, in the order the steps came in. */
    record Result(List<ExtractedRecipe.Ingredient> ingredients, List<List<ExtractedRecipe.ItemRef>> refs) {
    }

    /** {@code calculated}: the total was added up here, so it has no source of its own. */
    private record Merged(Row row, boolean calculated) {
    }

    private record StepUse(int step, List<Amount> amounts) {
        boolean known() {
            return !amounts.isEmpty();
        }

        boolean stated() {
            return amounts.stream().allMatch(Amount::stated);
        }
    }

    /**
     * The amount as it may be used, or null. What is only seen can be counted (2 eggs) but not weighed: a stated
     * weight, volume or spoon that was only seen becomes an estimate, and an estimated weight or volume is dropped.
     */
    Amount amount(BigDecimal quantity, String unit, String source, List<RawExtractedRecipe.Evidence> rawEvidence) {
        if (quantity == null || quantity.signum() <= 0) {
            return null;
        }
        List<RecipeQualityResponse.Evidence> evidence = EvidenceCleaner.clean(rawEvidence);
        boolean stated = ExtractedRecipeSanitizer.isStated(source);
        if (EvidenceCleaner.onlySeen(evidence)) {
            boolean spoon = isSpoon(unit);
            boolean weighed = !spoon && unitConverter.dimensionOf(unit(unit)).isPresent();
            if (weighed && !stated) {
                return null;
            }
            stated = stated && !spoon && !weighed;
        }
        return new Amount(quantity, unit, stated && !evidence.isEmpty(), evidence);
    }

    Result reconcile(List<Row> rows, List<List<Use>> usesByStep, RecipeQualityCollector quality) {
        Map<String, Row> rowsByKey = rows.stream().collect(Collectors.toMap(Row::key, row -> row));
        Map<String, List<Row>> groups = new LinkedHashMap<>();
        for (Row row : rows) {
            groups.computeIfAbsent(groupName(row), ignored -> new ArrayList<>()).add(row);
        }
        Map<String, String> finalKeys = new HashMap<>();
        groups.values().forEach(group -> group.forEach(row -> finalKeys.put(row.key(), group.getFirst().key())));
        Map<String, Long> stepsPerRow = usesByStep.stream()
                .flatMap(uses -> uses.stream().map(Use::key).distinct())
                .collect(Collectors.groupingBy(key -> key, Collectors.counting()));

        // Per final ingredient: the steps using it, with every known amount of that step.
        Map<String, Map<Integer, List<Amount>>> amounts = new HashMap<>();
        List<List<ExtractedRecipe.ItemRef>> refs = new ArrayList<>();
        for (int i = 0; i < usesByStep.size(); i++) {
            refs.add(new ArrayList<>());
            for (Use use : usesByStep.get(i)) {
                String finalKey = finalKeys.get(use.key());
                List<Amount> known = amounts.computeIfAbsent(finalKey, ignored -> new LinkedHashMap<>())
                        .computeIfAbsent(i, ignored -> new ArrayList<>());
                Amount amount = use.amount();
                boolean merged = groups.get(groupName(rowsByKey.get(use.key()))).size() > 1;
                if (amount == null && merged && stepsPerRow.get(use.key()) == 1 && known.isEmpty()) {
                    // The whole amount of a row that is about to be merged into another one.
                    amount = rowsByKey.get(use.key()).total();
                }
                if (amount != null) {
                    known.add(amount);
                }
            }
        }

        List<ExtractedRecipe.Ingredient> ingredients = new ArrayList<>();
        for (List<Row> group : groups.values()) {
            Merged merged = merge(group);
            List<StepUse> uses = amounts.getOrDefault(merged.row().key(), Map.of()).entrySet().stream()
                    .map(entry -> new StepUse(entry.getKey() + 1, entry.getValue()))
                    .toList();
            ingredients.add(reconcile(merged, uses, refs, quality));
        }
        return new Result(ingredients, refs);
    }

    private String groupName(Row row) {
        String name = normalizer.canonical(row.name());
        return name.isEmpty() ? row.key() : name;
    }

    private Merged merge(List<Row> group) {
        Row first = group.getFirst();
        if (group.size() == 1) {
            return new Merged(first, false);
        }
        String note = ExtractedRecipeSanitizer.clean(group.stream().map(Row::note).filter(Objects::nonNull).distinct()
                .collect(Collectors.joining("; ")), ExtractedRecipeSanitizer.MAX_NOTE);
        String unit = group.stream().map(Row::unit).filter(Objects::nonNull).findFirst().orElse(null);
        List<Amount> totals = group.stream().map(Row::total).toList();
        Amount total = null;
        if (totals.stream().allMatch(item -> item != null && convert(item, unit) != null)) {
            total = new Amount(totals.stream().map(item -> convert(item, unit)).reduce(BigDecimal.ZERO, BigDecimal::add),
                    unit, totals.stream().allMatch(Amount::stated), List.of());
        }
        return new Merged(new Row(first.key(), first.name(), unit, total, note), true);
    }

    private ExtractedRecipe.Ingredient reconcile(Merged merged, List<StepUse> uses,
                                                 List<List<ExtractedRecipe.ItemRef>> refs,
                                                 RecipeQualityCollector quality) {
        Row row = merged.row();
        boolean severalSteps = uses.size() > 1;
        List<Amount> known = uses.stream().flatMap(use -> use.amounts().stream()).toList();
        Amount total = row.total();
        if (total == null && !severalSteps && known.size() == 1) {
            // Used once with a known amount: that amount is the total.
            total = known.getFirst();
        }
        String unit = Stream.concat(
                        total == null ? known.stream().map(Amount::unit) : Stream.of(total.unit()),
                        Stream.concat(Stream.of(row).map(Row::unit), known.stream().map(Amount::unit)))
                .filter(Objects::nonNull).findFirst().orElse(null);

        BigDecimal sum = BigDecimal.ZERO;
        List<Integer> otherUnitSteps = new ArrayList<>();
        for (StepUse use : uses) {
            List<BigDecimal> converted = use.amounts().stream().map(item -> convert(item, unit))
                    .filter(Objects::nonNull).toList();
            BigDecimal quantity = converted.isEmpty() ? null : plain(converted.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
            String other = use.amounts().stream().filter(item -> convert(item, unit) == null)
                    .map(item -> format(item.quantity(), item.unit())).collect(Collectors.joining(" + "));
            if (!other.isEmpty()) {
                otherUnitSteps.add(use.step());
            }
            if (quantity != null) {
                sum = sum.add(quantity);
            }
            refs.get(use.step() - 1).add(new ExtractedRecipe.ItemRef(row.key(), quantity, other.isEmpty() ? null : other));
        }
        List<Integer> unknownSteps = severalSteps
                ? uses.stream().filter(use -> !use.known()).map(StepUse::step).toList() : List.of();
        List<Integer> estimatedSteps = severalSteps
                ? uses.stream().filter(use -> use.known() && !use.stated()).map(StepUse::step).toList() : List.of();

        BigDecimal saved = total == null ? null : plain(total.quantity());
        boolean calculated = merged.calculated();
        String name = row.name();
        if (!otherUnitSteps.isEmpty()) {
            quality.warn(QualityWarningType.UNIT_MISMATCH, row.key(), otherUnitSteps, saved == null
                    ? name + ": các bước dùng đơn vị không quy đổi được cho nhau nên chưa có tổng."
                    : name + ": tổng " + format(saved, unit) + " nhưng " + stepList(otherUnitSteps)
                    + " dùng đơn vị không quy đổi được nên chưa đối chiếu được. Đã lưu " + format(saved, unit) + ".");
        } else if (saved == null && (known.isEmpty() || !unknownSteps.isEmpty())) {
            quality.warn(QualityWarningType.MISSING, row.key(), known.isEmpty()
                    ? uses.stream().map(StepUse::step).toList() : unknownSteps, known.isEmpty()
                    ? name + ": video không nói rõ lượng dùng."
                    : name + ": video không nói rõ lượng ở " + stepList(unknownSteps) + " nên chưa có tổng.");
        } else if (saved == null) {
            saved = plain(sum);
            calculated = true;
            warnEstimatedSteps(row, estimatedSteps, quality);
        } else if (!known.isEmpty() && (unknownSteps.isEmpty() ? sum.compareTo(saved) != 0 : sum.compareTo(saved) > 0)) {
            BigDecimal given = saved;
            if (!total.stated() && unknownSteps.isEmpty() && known.stream().allMatch(Amount::stated)) {
                saved = plain(sum);
                calculated = true;
            }
            quality.warn(QualityWarningType.MISMATCH, row.key(), uses.stream().map(StepUse::step).toList(),
                    name + ": " + (total.stated() ? "video nói tổng " : "AI ước lượng tổng ") + format(given, unit)
                            + " nhưng các bước cộng lại " + format(plain(sum), unit) + ". Đã lưu " + format(saved, unit)
                            + ", hãy kiểm tra lại.");
        } else if (!unknownSteps.isEmpty()) {
            quality.warn(QualityWarningType.MISSING, row.key(), unknownSteps,
                    name + ": video không nói rõ lượng ở " + stepList(unknownSteps) + ".");
        } else if (!total.stated()) {
            quality.warn(QualityWarningType.ESTIMATED, row.key(), uses.stream().map(StepUse::step).toList(),
                    name + ": video không nói rõ lượng, " + format(saved, unit) + " là do AI ước lượng.");
        } else {
            warnEstimatedSteps(row, estimatedSteps, quality);
        }

        if (saved == null) {
            quality.missing();
        } else if (!calculated) {
            quality.source(QualitySourceField.INGREDIENT_QUANTITY, row.key(), null, total.stated(), total.evidence());
        }
        if (severalSteps) {
            for (StepUse use : uses) {
                if (use.known()) {
                    quality.source(QualitySourceField.STEP_INGREDIENT_QUANTITY, row.key(), use.step(), use.stated(),
                            use.amounts().stream().flatMap(item -> item.evidence().stream()).limit(2).toList());
                } else {
                    quality.missing();
                }
            }
        }
        return new ExtractedRecipe.Ingredient(row.key(), name, unit, saved, row.note());
    }

    private static void warnEstimatedSteps(Row row, List<Integer> steps, RecipeQualityCollector quality) {
        if (!steps.isEmpty()) {
            quality.warn(QualityWarningType.ESTIMATED, row.key(), steps,
                    row.name() + ": lượng ở " + stepList(steps) + " là do AI ước lượng.");
        }
    }

    /** The amount in {@code to}, or null when it cannot be converted. A missing unit counts as the same unit. */
    private BigDecimal convert(Amount amount, String to) {
        if (amount.unit() == null || to == null) {
            return amount.quantity();
        }
        return unitConverter.convert(amount.quantity(), unit(amount.unit()), unit(to)).orElse(null);
    }

    private boolean isSpoon(String unit) {
        return Stream.of(normalizer.normalize(unit).split(" ")).anyMatch(SPOON_WORDS::contains);
    }

    private static MeasurementUnit unit(String name) {
        return name == null ? null : MeasurementUnit.builder().name(name).build();
    }

    private static BigDecimal plain(BigDecimal value) {
        return UnitConverter.plain(value.setScale(QUANTITY_SCALE, RoundingMode.HALF_UP));
    }

    private static String format(BigDecimal quantity, String unit) {
        return UnitConverter.plain(quantity).toPlainString() + (unit == null ? "" : " " + unit);
    }

    static String stepList(List<Integer> steps) {
        return "bước " + steps.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }
}
