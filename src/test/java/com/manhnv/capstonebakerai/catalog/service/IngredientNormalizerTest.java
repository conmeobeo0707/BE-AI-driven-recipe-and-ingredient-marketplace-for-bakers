package com.manhnv.capstonebakerai.catalog.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test cases for IngredientNormalizer.normalize.
 * UTCID numbers match sheet "NormalizeIngredientName" in Report5_Unit Test.
 */
public class IngredientNormalizerTest {

    private final IngredientNormalizer normalizer = new IngredientNormalizer();

    // UTCID01
    @Test
    void normalize_vietnameseWithDiacriticsAndUppercase_shouldRemoveDiacriticsAndLowercase() {
        assertThat(normalizer.normalize("Bột Mì")).isEqualTo("bot mi");
    }

    // UTCID02
    @Test
    void normalize_letterD_shouldBecomePlainD() {
        assertThat(normalizer.normalize("Đường đỏ")).isEqualTo("duong do");
    }

    // UTCID03
    @Test
    void normalize_punctuationAndExtraSpaces_shouldBecomeSingleSpaces() {
        assertThat(normalizer.normalize("  Trứng-gà!!   (loại 1) ")).isEqualTo("trung ga loai 1");
    }

    // UTCID04
    @Test
    void normalize_null_shouldReturnEmptyString() {
        assertThat(normalizer.normalize(null)).isEmpty();
    }

    // UTCID05
    @Test
    void normalize_blank_shouldReturnEmptyString() {
        assertThat(normalizer.normalize("   ")).isEmpty();
    }

    // UTCID06
    @Test
    void normalize_onlySymbols_shouldReturnEmptyString() {
        assertThat(normalizer.normalize("@@@ !!")).isEmpty();
    }

    @Test
    void canonical_vietnameseWithUppercase_shouldKeepDiacriticsAndLowercase() {
        assertThat(normalizer.canonical("Bột Mì")).isEqualTo("bột mì");
        assertThat(normalizer.canonical("ĐƯỜNG")).isEqualTo("đường");
    }

    @Test
    void canonical_namesDifferingOnlyByDiacritics_shouldStayDifferent() {
        assertThat(normalizer.canonical("bơ")).isNotEqualTo(normalizer.canonical("bò"));
        assertThat(normalizer.canonical("Bột mì")).isNotEqualTo(normalizer.canonical("bot mi"));
    }

    @Test
    void canonical_decomposedInput_shouldEqualComposedInput() {
        String decomposed = "Bơ"; // "Bơ" written as o + combining horn
        assertThat(normalizer.canonical(decomposed)).isEqualTo(normalizer.canonical("Bơ")).isEqualTo("bơ");
    }

    @Test
    void canonical_punctuationAndExtraSpaces_shouldBecomeSingleSpaces() {
        assertThat(normalizer.canonical("  Trứng-gà!!   (loại 1) ")).isEqualTo("trứng gà loại 1");
    }

    @Test
    void canonical_nullBlankOrOnlySymbols_shouldReturnEmptyString() {
        assertThat(normalizer.canonical(null)).isEmpty();
        assertThat(normalizer.canonical("   ")).isEmpty();
        assertThat(normalizer.canonical("@@@ !!")).isEmpty();
    }

    @Test
    void tidy_shouldComposeTrimAndCollapseSpacesButKeepCase() {
        assertThat(normalizer.tidy("  Bơ   lạt ")).isEqualTo("Bơ lạt");
        assertThat(normalizer.tidy(null)).isNull();
    }
}
