package com.manhnv.capstonebakerai.recipe.ingredientalias.service;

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
}
