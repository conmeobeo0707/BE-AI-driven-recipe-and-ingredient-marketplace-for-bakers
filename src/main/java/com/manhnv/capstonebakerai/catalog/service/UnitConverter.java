package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

//convert unit for image recognition
@Component
@RequiredArgsConstructor
public class UnitConverter {

    public enum Dimension { MASS, VOLUME }

    private record Factor(Dimension dimension, BigDecimal toBase) {
    }

    // Keys are normalized names (IngredientNormalizer): lowercase, no diacritics, single spaces.
    // "cốc" (cup) is left out on purpose: its size varies too much in Vietnamese recipes.
    private static final Map<String, Factor> FACTORS = new HashMap<>();

    static {
        put(Dimension.MASS, "1", "g", "gr", "gram", "grams", "gam");
        put(Dimension.MASS, "0.001", "mg", "milligram", "milligrams");
        put(Dimension.MASS, "1000", "kg", "kilogram", "kilograms", "kilogam");
        put(Dimension.MASS, "28.349523125", "oz", "ounce", "ounces");
        put(Dimension.MASS, "453.59237", "lb", "lbs", "pound", "pounds");
        put(Dimension.VOLUME, "1", "ml", "milliliter", "milliliters", "millilitre", "millilitres", "mililit");
        put(Dimension.VOLUME, "1000", "l", "lit", "liter", "liters", "litre", "litres");
        put(Dimension.VOLUME, "29.5735295625", "fl oz", "floz", "fluid ounce", "fluid ounces");
        put(Dimension.VOLUME, "5", "muong ca phe", "thia ca phe", "tsp", "teaspoon", "teaspoons");
        put(Dimension.VOLUME, "15", "muong canh", "thia canh", "tbsp", "tablespoon", "tablespoons");
    }

    private final IngredientNormalizer normalizer;

    /** Mass or volume for a known unit; empty for count units ("quả", "gói") and unknown ones. */
    public Optional<Dimension> dimensionOf(MeasurementUnit unit) {
        return factorOf(unit).map(Factor::dimension);
    }

    /** How many grams or millilitres one of this unit is; empty for count units and unknown ones. */
    public Optional<BigDecimal> baseFactor(MeasurementUnit unit) {
        return factorOf(unit).map(Factor::toBase);
    }

    /** True when a quantity in {@code from} can be expressed in {@code to}. */
    public boolean canConvert(MeasurementUnit from, MeasurementUnit to) {
        if (from == null || to == null) {
            return false;
        }
        if (sameUnit(from, to)) {
            return true;
        }
        Optional<Factor> source = factorOf(from);
        Optional<Factor> target = factorOf(to);
        return source.isPresent() && target.isPresent()
                && source.get().dimension() == target.get().dimension();
    }

    /**
     * {@code quantity} expressed in {@code to}, or empty when the units cannot be compared
     * (different dimensions, a count unit against another unit, or a missing value).
     */
    public Optional<BigDecimal> convert(BigDecimal quantity, MeasurementUnit from, MeasurementUnit to) {
        if (quantity == null || !canConvert(from, to)) {
            return Optional.empty();
        }
        if (sameUnit(from, to)) {
            return Optional.of(quantity);
        }
        BigDecimal base = quantity.multiply(factorOf(from).orElseThrow().toBase());
        return Optional.of(plain(base.divide(factorOf(to).orElseThrow().toBase(), MathContext.DECIMAL64)));
    }

    /** Drops trailing zeros without switching to exponent form, so JSON shows 200 rather than 2E+2. */
    public static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private boolean sameUnit(MeasurementUnit a, MeasurementUnit b) {
        if (a.getId() != null && b.getId() != null) {
            return a.getId().equals(b.getId());
        }
        String nameA = normalizer.normalize(a.getName());
        return !nameA.isEmpty() && Objects.equals(nameA, normalizer.normalize(b.getName()));
    }

    private Optional<Factor> factorOf(MeasurementUnit unit) {
        if (unit == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(FACTORS.get(normalizer.normalize(unit.getName())));
    }

    private static void put(Dimension dimension, String toBase, String... names) {
        Factor factor = new Factor(dimension, new BigDecimal(toBase));
        for (String name : names) {
            FACTORS.put(name, factor);
        }
    }
}
