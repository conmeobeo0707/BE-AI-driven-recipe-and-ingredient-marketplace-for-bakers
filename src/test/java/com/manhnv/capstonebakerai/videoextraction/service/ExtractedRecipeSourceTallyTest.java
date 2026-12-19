package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Ingredient;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.IngredientRef;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Step;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Tool;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.ToolRef;
import com.manhnv.capstonebakerai.videoextraction.enums.SourceStatsLeaf;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** How the sanitizer classifies every slot of the source stats. */
class ExtractedRecipeSourceTallyTest {

    private static final String EV = "00:10 - nói trong video";

    private final ExtractedRecipeSanitizer sanitizer = new ExtractedRecipeSanitizer();

    // stated, estimated, derived, missing
    private static SourceTally.Counts counts(int stated, int estimated, int derived, int missing) {
        return new SourceTally.Counts(stated, estimated, derived, missing);
    }

    private static RawExtractedRecipe recipe(Integer prep, String prepEvidence, Integer cook, Integer total,
                                             List<Tool> tools, List<Ingredient> ingredients, List<Step> steps) {
        return new RawExtractedRecipe(true, null, null, null, null,
                prep, prepEvidence, cook, EV, total, EV, null,
                tools, ingredients, steps,
                null, null, null, null, null, null, null, null);
    }

    private static Ingredient ingredient(String key, String quantity, String source, String evidence) {
        return new Ingredient(key, "Bột " + key, "g", quantity == null ? null : new BigDecimal(quantity), source,
                evidence, null, null, null);
    }

    private static IngredientRef use(String key, String quantity, String source, String evidence) {
        return new IngredientRef(key, quantity == null ? null : new BigDecimal(quantity), source, evidence);
    }

    private static Step step(int number, Integer duration, String durationSource, String type, IngredientRef... uses) {
        return new Step(number, "Bước " + number, duration, durationSource, EV, null, type, List.of(), List.of(uses),
                "STATED", EV, null, null);
    }

    @Test
    void of_recipeInfo_shouldUseSourceAndNeedEvidenceToBeStated() {
        RawExtractedRecipe raw = new RawExtractedRecipe(true, "Bánh bông lan", "Bánh bông lan trứng muối", "Mô tả",
                "EASY", null, null, null, null, null, null, 4,
                List.of(), List.of(), List.of(),
                "STATED", "00:02 - bánh bông lan trứng muối",
                "STATED", null,
                "ESTIMATED", "00:00 - các thao tác đơn giản",
                null, null);

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        assertThat(tally.of(SourceStatsLeaf.TITLE)).isEqualTo(counts(1, 0, 0, 0));
        // STATED without evidence counts as ESTIMATED.
        assertThat(tally.of(SourceStatsLeaf.CATEGORY_NAME)).isEqualTo(counts(0, 1, 0, 0));
        assertThat(tally.of(SourceStatsLeaf.DIFFICULTY)).isEqualTo(counts(0, 1, 0, 0));
        // A value with no source is ESTIMATED.
        assertThat(tally.of(SourceStatsLeaf.SERVINGS)).isEqualTo(counts(0, 1, 0, 0));
        // No steps: the times come from the video only, and it gives none.
        assertThat(tally.of(SourceStatsLeaf.RECIPE_TIMES)).isEqualTo(counts(0, 0, 0, 3));
    }

    @Test
    void of_missingRecipeInfo_shouldBeMissing() {
        RawExtractedRecipe raw = new RawExtractedRecipe(true, null, " ", null, "unknown", null, null, null, null,
                null, null, 0, List.of(), List.of(), List.of(),
                "STATED", EV, "STATED", EV, "STATED", EV, "STATED", EV);

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        for (SourceStatsLeaf leaf : List.of(SourceStatsLeaf.TITLE, SourceStatsLeaf.CATEGORY_NAME,
                SourceStatsLeaf.DIFFICULTY, SourceStatsLeaf.SERVINGS)) {
            assertThat(tally.of(leaf)).as(leaf.name()).isEqualTo(counts(0, 0, 0, 1));
        }
    }

    @Test
    void of_ingredientTotal_shouldBeStatedEstimatedDerivedOrMissing() {
        RawExtractedRecipe raw = recipe(null, null, null, null, List.of(),
                List.of(ingredient("a", "100", "STATED", "00:20 - 100g"),   // kept as the video gives it
                        ingredient("b", "50", "STATED", null),                // no evidence
                        ingredient("c", "30", "ESTIMATED", "00:30 - ước"),
                        ingredient("d", "100", "STATED", "00:40 - 100g"),    // raised to cover the steps
                        ingredient("e", null, null, null),                   // taken from the steps
                        ingredient("f", null, null, null)),                  // never known
                List.of(step(1, 5, "STATED", "PREPARATION",
                                use("d", "80", "STATED", EV), use("e", "10", "STATED", EV)),
                        step(2, 5, "STATED", "PREPARATION",
                                use("d", "40", "STATED", EV), use("e", "15", "STATED", EV))));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.ingredients()).extracting(ExtractedRecipe.Ingredient::quantity)
                .containsExactly(new BigDecimal("100"), new BigDecimal("50"), new BigDecimal("30"),
                        new BigDecimal("120"), new BigDecimal("25"), null);
        assertThat(result.sourceTally().of(SourceStatsLeaf.INGREDIENT_QUANTITY)).isEqualTo(counts(1, 2, 2, 1));
    }

    @Test
    void of_stepIngredientWithoutQuantity_shouldBeDerivedOnlyWhenInOneStep() {
        RawExtractedRecipe raw = recipe(null, null, null, null, List.of(),
                List.of(ingredient("a", "100", "STATED", EV), ingredient("b", "100", "STATED", EV)),
                List.of(step(1, 5, "STATED", "PREPARATION", use("a", null, null, null), use("b", "60", "ESTIMATED", EV)),
                        step(2, 5, "STATED", "PREPARATION", use("b", null, null, null))));

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        // a: one step, whole amount -> DERIVED; b: 60 estimated, then null in a second step -> MISSING
        assertThat(tally.of(SourceStatsLeaf.STEP_INGREDIENT_QUANTITY)).isEqualTo(counts(0, 1, 1, 1));
    }

    @Test
    void of_recipeTimes_shouldBeStatedOnlyWhenVideoMatchesSteps() {
        RawExtractedRecipe raw = recipe(10, "00:05 - chuẩn bị 10 phút", 99, null, List.of(), List.of(),
                List.of(step(1, 10, "STATED", "PREPARATION"), step(2, 30, "STATED", "COOKING")));

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        // prep 10 = steps 10 -> STATED; cook 99 != 30 -> DERIVED; total not given -> DERIVED
        assertThat(tally.of(SourceStatsLeaf.RECIPE_TIMES)).isEqualTo(counts(1, 0, 2, 0));
    }

    @Test
    void of_recipeTimesWithoutEvidenceOrDurations_shouldNotBeStated() {
        RawExtractedRecipe raw = recipe(10, null, null, 40, List.of(), List.of(),
                List.of(step(1, 10, "STATED", "PREPARATION"), step(2, null, null, "COOKING")));

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        // prep matches but has no evidence -> ESTIMATED; cook has no duration at all -> MISSING;
        // total: a step lacks its duration so 40 cannot be confirmed -> DERIVED from the known 10
        assertThat(tally.of(SourceStatsLeaf.RECIPE_TIMES)).isEqualTo(counts(0, 1, 1, 1));
    }

    @Test
    void of_recipeTimesWithoutSteps_shouldComeFromVideo() {
        RawExtractedRecipe raw = recipe(15, "00:05 - 15 phút", null, null, List.of(), List.of(), List.of());

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        assertThat(tally.of(SourceStatsLeaf.RECIPE_TIMES)).isEqualTo(counts(1, 0, 0, 2));
    }

    @Test
    void of_stepsToolsAndNotes_shouldBeCountedOnlyWhenTheyExist() {
        RawExtractedRecipe raw = recipe(null, null, null, null,
                List.of(new Tool("t1", "Tô", BigDecimal.ONE, "tô lớn", "STATED", EV, "ESTIMATED", EV),
                        new Tool("t2", "Phới", null, " ", null, null, null, null)),
                List.of(new Ingredient("i1", "Bột", "g", null, null, null, "rây mịn", "STATED", EV),
                        ingredient("i2", null, null, null)),
                List.of(new Step(1, "Trộn bột", 5, "ESTIMATED", EV, "trộn nhẹ tay", "PREPARATION",
                                List.of(new ToolRef("t1", BigDecimal.ONE, "STATED", EV), new ToolRef("t2", null, null, null),
                                        new ToolRef("t1", BigDecimal.TEN, "STATED", EV)),
                                List.of(), "STATED", EV, "STATED", null),
                        new Step(2, "Nướng", null, null, null, null, "COOKING", null, null, "ESTIMATED", EV, null, null)));

        SourceTally tally = sanitizer.sanitize(raw).sourceTally();

        assertThat(tally.of(SourceStatsLeaf.TOOL_QUANTITY)).isEqualTo(counts(1, 0, 0, 1));
        assertThat(tally.of(SourceStatsLeaf.TOOL_NOTE)).isEqualTo(counts(0, 1, 0, 0));
        assertThat(tally.of(SourceStatsLeaf.INGREDIENT_NOTE)).isEqualTo(counts(1, 0, 0, 0));
        assertThat(tally.of(SourceStatsLeaf.STEP_INSTRUCTION)).isEqualTo(counts(1, 1, 0, 0));
        assertThat(tally.of(SourceStatsLeaf.STEP_DURATION)).isEqualTo(counts(0, 1, 0, 1));
        // notes "trộn nhẹ tay" is STATED without evidence; step 2 has no notes and is not counted
        assertThat(tally.of(SourceStatsLeaf.STEP_NOTES)).isEqualTo(counts(0, 1, 0, 0));
        // t1 counted once (the first reference wins), t2 has no quantity
        assertThat(tally.of(SourceStatsLeaf.STEP_TOOL_QUANTITY)).isEqualTo(counts(1, 0, 0, 1));
    }

    @Test
    void of_notABakingRecipe_shouldHaveNoSlots() {
        assertThat(sanitizer.sanitize(null).sourceTally().counts()).isEmpty();
    }
}
