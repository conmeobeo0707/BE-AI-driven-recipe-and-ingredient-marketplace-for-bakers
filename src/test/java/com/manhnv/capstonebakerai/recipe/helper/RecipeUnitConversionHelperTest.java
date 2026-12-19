package com.manhnv.capstonebakerai.recipe.helper;

import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.recipe.helper.RecipeUnitConversionHelper.Problem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RecipeUnitConversionHelperTest {

    private final RecipeUnitConversionHelper helper = new RecipeUnitConversionHelper(
            new UnitConverter(new IngredientNormalizer()), mock(CatalogItemResolver.class));

    private static MeasurementUnit unit(String name) {
        return MeasurementUnit.builder().id(UUID.randomUUID()).name(name).build();
    }

    private final MeasurementUnit gram = unit("g");
    private final MeasurementUnit kilogram = unit("kg");
    private final MeasurementUnit pound = unit("lb");
    private final MeasurementUnit ounce = unit("oz");
    private final MeasurementUnit millilitre = unit("ml");
    private final MeasurementUnit egg = unit("quả");

    // UTCID01
    @Test
    void convert_gramToKilogramWithin3Decimals_shouldSucceed() {
        // 5 g -> 0.005 kg fits in 3 decimals.
        RecipeUnitConversionHelper.Conversion conversion = helper.convert(new BigDecimal("5"), gram, kilogram);
        assertThat(conversion.ok()).isTrue();
        assertThat(conversion.quantity()).isEqualByComparingTo("0.005");
    }

    // UTCID02
    @Test
    void convert_resultNeedsMoreThan3Decimals_shouldReturnTooManyDecimals() {
        // 0.5 g -> 0.0005 kg would need rounding: refused.
        RecipeUnitConversionHelper.Conversion conversion = helper.convert(new BigDecimal("0.5"), gram, kilogram);
        assertThat(conversion.problem()).isEqualTo(Problem.TOO_MANY_DECIMALS);
        assertThat(conversion.quantity()).isEqualByComparingTo("0.0005");
    }

    // UTCID03
    @Test
    void convert_differentDimensionsOrMissingUnit_shouldReturnNotConvertible() {
        assertThat(helper.convert(BigDecimal.ONE, gram, millilitre).problem()).isEqualTo(Problem.NOT_CONVERTIBLE);
        assertThat(helper.convert(BigDecimal.ONE, egg, gram).problem()).isEqualTo(Problem.NOT_CONVERTIBLE);
        assertThat(helper.convert(BigDecimal.ONE, gram, null).problem()).isEqualTo(Problem.NOT_CONVERTIBLE);
    }

    // UTCID04
    @Test
    void convert_sameUnitOrNoUnits_shouldReturnQuantityUnchanged() {
        // Same unit (or no unit on both sides) is returned unchanged.
        assertThat(helper.convert(new BigDecimal("1.2345"), gram, gram).quantity()).isEqualByComparingTo("1.2345");
        assertThat(helper.convert(new BigDecimal("2"), null, null).ok()).isTrue();
        assertThat(helper.convert(new BigDecimal("3"), egg, egg).ok()).isTrue();
    }

    // UTCID01
    @Test
    void smallestCommonUnit_sameDimension_shouldReturnSmallestUnit() {
        assertThat(helper.smallestCommonUnit(List.of(kilogram, gram))).contains(gram);
        assertThat(helper.smallestCommonUnit(List.of(pound, ounce))).contains(ounce);
    }

    // UTCID02
    @Test
    void smallestCommonUnit_differentDimensionsOrNull_shouldReturnEmpty() {
        assertThat(helper.smallestCommonUnit(List.of(gram, millilitre))).isEmpty();
        assertThat(helper.smallestCommonUnit(List.of(gram, egg))).isEmpty();
        assertThat(helper.smallestCommonUnit(Arrays.asList(gram, null))).isEmpty();
    }

    // UTCID03
    @Test
    void smallestCommonUnit_kilogramAndPound_shouldReturnPoundButRefuseConversion() {
        // kg and lb share a dimension, but 1 kg is 2.2046... lb: the smallest is lb and the conversion is refused.
        assertThat(helper.smallestCommonUnit(List.of(kilogram, pound))).contains(pound);
        assertThat(helper.convert(BigDecimal.ONE, kilogram, pound).problem()).isEqualTo(Problem.TOO_MANY_DECIMALS);
    }
}
