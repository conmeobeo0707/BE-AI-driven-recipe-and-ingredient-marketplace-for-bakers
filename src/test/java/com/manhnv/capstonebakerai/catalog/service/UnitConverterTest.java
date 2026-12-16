package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test cases for UnitConverter.
 * UTCID numbers match sheets "ConvertUnit" and "GetUnitDimension" in Report5_Unit Test.
 */
public class UnitConverterTest {

    private final UnitConverter converter = new UnitConverter(new IngredientNormalizer());

    private static MeasurementUnit unit(String name) {
        return MeasurementUnit.builder().id(UUID.randomUUID()).name(name).build();
    }

    private static final MeasurementUnit G = unit("g");
    private static final MeasurementUnit KG = unit("kg");
    private static final MeasurementUnit ML = unit("ml");
    private static final MeasurementUnit OZ = unit("oz");
    private static final MeasurementUnit TSP = unit("muỗng cà phê");
    private static final MeasurementUnit TBSP = unit("muỗng canh");
    private static final MeasurementUnit EGG = unit("quả");
    private static final MeasurementUnit PIECE = unit("cái");

    @Nested
    class ConvertUnit {

        // UTCID01
        @Test
        void convert_gramsToKilograms_shouldDivideByThousand() {
            assertThat(converter.convert(new BigDecimal("1500"), G, KG))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("1.5"));
        }

        // UTCID02
        @Test
        void convert_kilogramsToGrams_shouldMultiplyByThousand() {
            assertThat(converter.convert(new BigDecimal("0.5"), KG, G))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("500"));
        }

        // UTCID03
        @Test
        void convert_ouncesToGrams_shouldUseExactFactor() {
            assertThat(converter.convert(BigDecimal.ONE, OZ, G))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("28.349523125"));
        }

        // UTCID04
        @Test
        void convert_tablespoonsToMillilitres_shouldMultiplyByFifteen() {
            assertThat(converter.convert(new BigDecimal("2"), TBSP, ML))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("30"));
        }

        // UTCID05
        @Test
        void convert_teaspoonsToTablespoons_shouldGoThroughMillilitres() {
            assertThat(converter.convert(new BigDecimal("3"), TSP, TBSP))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("1"));
        }

        // UTCID06
        @Test
        void convert_sameCountUnit_shouldKeepQuantity() {
            assertThat(converter.convert(new BigDecimal("3"), EGG, EGG))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("3"));
        }

        // UTCID07
        @Test
        void convert_unknownUnitsWithSameNameAndNoId_shouldKeepQuantity() {
            MeasurementUnit a = MeasurementUnit.builder().name("Dl").build();
            MeasurementUnit b = MeasurementUnit.builder().name("dl").build();

            assertThat(converter.convert(new BigDecimal("2"), a, b))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("2"));
        }

        // UTCID08
        @Test
        void convert_aliasNameGram_shouldBeTreatedAsGrams() {
            assertThat(converter.convert(new BigDecimal("250"), unit("Gram"), KG))
                    .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("0.25"));
        }

        // UTCID09
        @Test
        void convert_massToVolume_shouldReturnEmpty() {
            assertThat(converter.convert(new BigDecimal("100"), G, ML)).isEmpty();
            assertThat(converter.canConvert(G, ML)).isFalse();
        }

        // UTCID10
        @Test
        void convert_countUnitToMass_shouldReturnEmpty() {
            assertThat(converter.convert(new BigDecimal("2"), EGG, G)).isEmpty();
        }

        // UTCID11
        @Test
        void convert_twoDifferentCountUnits_shouldReturnEmpty() {
            assertThat(converter.convert(new BigDecimal("2"), EGG, PIECE)).isEmpty();
        }

        // UTCID12
        @Test
        void convert_nullQuantity_shouldReturnEmpty() {
            assertThat(converter.convert(null, G, KG)).isEmpty();
        }

        // UTCID13
        @Test
        void convert_nullUnit_shouldReturnEmpty() {
            assertThat(converter.convert(BigDecimal.TEN, null, G)).isEmpty();
            assertThat(converter.canConvert(G, null)).isFalse();
        }

        // UTCID14
        @Test
        void convert_resultWithTrailingZeros_shouldUsePlainNotation() {
            assertThat(converter.convert(new BigDecimal("0.2"), KG, G))
                    .hasValueSatisfying(v -> assertThat(v.toString()).isEqualTo("200"));
        }
    }

    @Nested
    class GetUnitDimension {

        // UTCID01
        @Test
        void dimensionOf_massUnit_shouldReturnMass() {
            assertThat(converter.dimensionOf(KG)).contains(UnitConverter.Dimension.MASS);
        }

        // UTCID02
        @Test
        void dimensionOf_vietnameseSpoonUnit_shouldReturnVolume() {
            assertThat(converter.dimensionOf(TSP)).contains(UnitConverter.Dimension.VOLUME);
        }

        // UTCID03
        @Test
        void dimensionOf_countUnit_shouldReturnEmpty() {
            assertThat(converter.dimensionOf(EGG)).isEmpty();
        }

        // UTCID04
        @Test
        void dimensionOf_cup_shouldReturnEmpty() {
            assertThat(converter.dimensionOf(unit("cốc"))).isEmpty();
        }

        // UTCID05
        @Test
        void dimensionOf_null_shouldReturnEmpty() {
            assertThat(converter.dimensionOf(null)).isEmpty();
        }
    }
}
