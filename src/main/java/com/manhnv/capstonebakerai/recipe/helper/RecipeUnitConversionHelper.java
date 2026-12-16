package com.manhnv.capstonebakerai.recipe.helper;

import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.recipe.dto.request.IngredientEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.exception.RecipeStepErrors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Converts recipe quantities between units with {@link UnitConverter}. Recipe quantities keep
 * {@value #MAX_DECIMALS} decimals, so a conversion that needs more (5 g -> 0.005 kg is fine, 0.5 g -> 0.0005 kg
 * is not) is refused instead of being rounded without anyone noticing.
 */
@Component
@RequiredArgsConstructor
public class RecipeUnitConversionHelper {

    public static final int MAX_DECIMALS = 3;

    private final UnitConverter unitConverter;
    private final CatalogItemResolver catalogItemResolver;

    public enum Problem {
        // g against ml, a count unit against another unit, or a unit on one side only.
        NOT_CONVERTIBLE,
        // The result needs more than MAX_DECIMALS decimals in the target unit.
        TOO_MANY_DECIMALS
    }

    /** quantity is the converted amount (also set with TOO_MANY_DECIMALS, for the message); problem is null when it worked. */
    public record Conversion(BigDecimal quantity, Problem problem) {
        public boolean ok() {
            return problem == null;
        }
    }

    public Conversion convert(BigDecimal quantity, MeasurementUnit from, MeasurementUnit to) {
        if (sameUnit(from, to)) {
            return new Conversion(quantity, null);
        }
        Optional<BigDecimal> converted = unitConverter.convert(quantity, from, to);
        if (converted.isEmpty()) {
            return new Conversion(null, Problem.NOT_CONVERTIBLE);
        }
        BigDecimal value = UnitConverter.plain(converted.get());
        return value.scale() > MAX_DECIMALS
                ? new Conversion(value, Problem.TOO_MANY_DECIMALS)
                : new Conversion(value, null);
    }

    /**
     * The smallest of these units (g before kg, ml before l), so that adding them up loses nothing;
     * empty when they cannot all be converted into each other (a missing unit, a count unit, g against ml).
     */
    public Optional<MeasurementUnit> smallestCommonUnit(Collection<MeasurementUnit> units) {
        if (units.isEmpty() || units.stream().anyMatch(Objects::isNull)) {
            return Optional.empty();
        }
        MeasurementUnit first = units.iterator().next();
        boolean allConvertible = units.stream()
                .allMatch(unit -> unitConverter.baseFactor(unit).isPresent() && unitConverter.canConvert(first, unit));
        if (!allConvertible) {
            return Optional.empty();
        }
        return units.stream().min(Comparator.comparing(unit -> unitConverter.baseFactor(unit).orElseThrow()));
    }

    /**
     * Rewrites each step ingredient into the unit the creator chose on the recipe's ingredient line, so the steps
     * add up in one unit before they are checked against the recipe and saved (steps store no unit of their own).
     * A step without unitId is taken to be in the recipe line's unit. Ingredients missing from the recipe are left
     * for {@link RecipeStepResourceHelper#validateEmbeddedRecipe} to report.
     */
    public void convertStepUnitsToRecipeUnits(List<IngredientEmbeddedRequest> recipeIngredients,
                                              List<RecipeStepEmbeddedRequest> steps) {
        Map<UUID, IngredientEmbeddedRequest> recipeLines = new HashMap<>();
        for (IngredientEmbeddedRequest line : nullToEmpty(recipeIngredients)) {
            recipeLines.putIfAbsent(line.getIngredientId(), line);
        }
        Map<UUID, MeasurementUnit> units = new HashMap<>();
        for (RecipeStepEmbeddedRequest step : nullToEmpty(steps)) {
            for (IngredientEmbeddedRequest item : nullToEmpty(step.getIngredients())) {
                IngredientEmbeddedRequest line = recipeLines.get(item.getIngredientId());
                if (line == null || item.getUnitId() == null || item.getQuantity() == null
                        || item.getUnitId().equals(line.getUnitId())) {
                    continue;
                }
                MeasurementUnit from = units.computeIfAbsent(item.getUnitId(), catalogItemResolver::publishedUnitOrNull);
                MeasurementUnit to = line.getUnitId() == null ? null
                        : units.computeIfAbsent(line.getUnitId(), catalogItemResolver::publishedUnitOrNull);
                Conversion conversion = convert(item.getQuantity(), from, to);
                if (conversion.problem() == Problem.NOT_CONVERTIBLE) {
                    throw RecipeStepErrors.stepUnitNotConvertible(item.getIngredientId(), step.getStepNumber(),
                            unitName(from), unitName(to));
                }
                if (conversion.problem() == Problem.TOO_MANY_DECIMALS) {
                    throw RecipeStepErrors.stepQuantityTooSmallForUnit(item.getIngredientId(), step.getStepNumber(),
                            UnitConverter.plain(item.getQuantity()), unitName(from), unitName(to), conversion.quantity());
                }
                item.setQuantity(conversion.quantity());
                item.setUnitId(line.getUnitId());
            }
        }
    }

    private static boolean sameUnit(MeasurementUnit a, MeasurementUnit b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a == b || (a.getId() != null && a.getId().equals(b.getId()));
    }

    private static String unitName(MeasurementUnit unit) {
        return unit == null ? null : unit.getName();
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
