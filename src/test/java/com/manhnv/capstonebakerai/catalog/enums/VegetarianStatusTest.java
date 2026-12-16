package com.manhnv.capstonebakerai.catalog.enums;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test cases for VegetarianStatus.ofRecipe (sheet "ComputeRecipeVegetarianStatus" in Report5_Unit Test).
 */
class VegetarianStatusTest {

    // UTCID01
    @Test
    void ofRecipe_allIngredientsVegetarian_shouldBeVegetarian() {
        assertThat(ofRecipe(List.of(VEGETARIAN, VEGETARIAN))).isEqualTo(VEGETARIAN);
    }

    // UTCID02
    @Test
    void ofRecipe_oneNonVegetarianIngredient_shouldBeNonVegetarianEvenWithUnknownOnes() {
        assertThat(ofRecipe(List.of(VEGETARIAN, UNKNOWN, NON_VEGETARIAN))).isEqualTo(NON_VEGETARIAN);
    }

    // UTCID03
    @Test
    void ofRecipe_oneUntaggedIngredient_shouldBeUnknown() {
        assertThat(ofRecipe(List.of(VEGETARIAN, UNKNOWN))).isEqualTo(UNKNOWN);
    }

    // UTCID04
    @Test
    void ofRecipe_noIngredients_shouldBeUnknown() {
        assertThat(ofRecipe(List.of())).isEqualTo(UNKNOWN);
        assertThat(ofRecipe(null)).isEqualTo(UNKNOWN);
    }
}
