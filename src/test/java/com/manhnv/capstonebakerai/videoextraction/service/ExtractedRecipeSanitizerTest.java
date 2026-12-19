package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Ingredient;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.IngredientRef;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Step;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Tool;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.ToolRef;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyCause;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractedRecipeSanitizerTest {

    private final ExtractedRecipeSanitizer sanitizer = new ExtractedRecipeSanitizer();

    @Test
    void sanitize_notRecipe_shouldKeepEveryFieldNullOrEmpty() {
        RawExtractedRecipe raw = recipe(false, 1, 2, null, List.of(), List.of());

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.isBakingRecipe()).isFalse();
        assertThat(result.title()).isNull();
        assertThat(result.tools()).isEmpty();
        assertThat(result.steps()).isEmpty();
        assertThat(result.discrepancies()).isEmpty();
    }

    @Test
    void sanitize_steps_shouldReferenceOnlyKnownKeysAndBeRenumbered() {
        RawExtractedRecipe raw = new RawExtractedRecipe(true, " Bánh mì ", "  Bánh mì chảo ", "Ngon", "medium",
                null, null, null, null, null, null, 0,
                List.of(new Tool("t1", "Chảo", BigDecimal.ONE, " chống dính ", null, null, null, null), new Tool("t1", "Tô", null, null, null, null, null, null),
                        new Tool("t3", " ", null, null, null, null, null, null)),
                List.of(new Ingredient("i1", "Hành tím", "g", new BigDecimal("20"), "STATED", null, "băm nhỏ", null, null),
                        new Ingredient(null, "Trứng", "quả", new BigDecimal("-2"), null, null, "  ", null, null)),
                List.of(
                        new Step(5, "Chiên trứng", 10, "STATED", null, null, "COOKING",
                                List.of(new ToolRef("t1", null, null, null), new ToolRef("t9", null, null, null)),
                                List.of(stated("i1", "20"), new IngredientRef("i1", null, null, null),
                                        new IngredientRef("missing", null, null, null)), null, null, null, null),
                        new Step(2, "Băm hành", 5, "STATED", null, "Băm nhỏ", "PREPARATION", List.of(), null, null, null, null, null),
                        new Step(3, "  ", 7, null, null, null, "COOKING", null, null, null, null, null, null),
                        new Step(4, "Trộn", null, null, null, null, "unknown", null, null, null, null, null, null)), null, null, null, null, null, null, null, null);

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.categoryName()).isEqualTo("Bánh mì");
        assertThat(result.title()).isEqualTo("Bánh mì chảo");
        assertThat(result.difficulty()).isEqualTo(DifficultyEnum.MEDIUM);
        assertThat(result.servings()).isNull();
        assertThat(result.tools()).extracting(ExtractedRecipe.Tool::key).containsExactly("t1", "t2");
        assertThat(result.ingredients()).extracting(ExtractedRecipe.Ingredient::key).containsExactly("i1", "i2");
        assertThat(result.ingredients().get(1).quantity()).isNull();
        assertThat(result.ingredients().get(1).note()).isNull();

        assertThat(result.steps()).extracting(ExtractedRecipe.Step::instruction)
                .containsExactly("Băm hành", "Trộn", "Chiên trứng");
        assertThat(result.steps().get(1).recipeStepType()).isEqualTo(RecipeStepType.COOKING);
        ExtractedRecipe.Step fry = result.steps().get(2);
        assertThat(fry.tools()).extracting(ExtractedRecipe.ItemRef::key).containsExactly("t1");
        assertThat(fry.ingredients()).containsExactly(new ExtractedRecipe.ItemRef("i1", new BigDecimal("20")));

        assertThat(result.prepTimeMinutes()).isEqualTo(5);
        assertThat(result.cookTimeMinutes()).isEqualTo(10);
        assertThat(result.discrepancies()).singleElement().satisfies(d -> {
            assertThat(d.type()).isEqualTo(ExtractionDiscrepancyType.MISSING_DATA);
            assertThat(d.message()).contains("Bước 2");
        });
    }

    @Test
    void sanitize_missingTotals_shouldBeFilledFromStepsWithoutDiscrepancy() {
        RawExtractedRecipe raw = recipe(true, null, null, null,
                List.of(ingredient("i1", null, null)),
                List.of(step(1, 10, "STATED", "PREPARATION", stated("i1", "100")),
                        step(2, 20, "ESTIMATED", "COOKING", stated("i1", "50"))));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.ingredients().getFirst().quantity()).isEqualByComparingTo("150");
        assertThat(result.prepTimeMinutes()).isEqualTo(10);
        assertThat(result.cookTimeMinutes()).isEqualTo(20);
        assertThat(result.discrepancies()).isEmpty();
    }

    @Test
    void sanitize_stepsAboveStatedTotal_shouldRaiseTotalAndBlameVideo() {
        RawExtractedRecipe raw = recipe(true, null, null, null,
                List.of(new Ingredient("i1", "Bột mì", "g", new BigDecimal("200"), "STATED", "00:30 - 200g bột", null, null, null)),
                List.of(step(1, 10, "STATED", "PREPARATION",
                                new IngredientRef("i1", new BigDecimal("150"), "STATED", "01:00 - 150g")),
                        step(2, 5, "STATED", "PREPARATION",
                                new IngredientRef("i1", new BigDecimal("100"), "STATED", "02:00 - 100g"))));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.ingredients().getFirst().quantity()).isEqualByComparingTo("250");
        assertThat(result.discrepancies()).singleElement().satisfies(d -> {
            assertThat(d.type()).isEqualTo(ExtractionDiscrepancyType.INGREDIENT_QUANTITY);
            assertThat(d.cause()).isEqualTo(ExtractionDiscrepancyCause.VIDEO_INCONSISTENT);
            assertThat(d.targetKey()).isEqualTo("i1");
            assertThat(d.statedValue()).isEqualByComparingTo("200");
            assertThat(d.computedValue()).isEqualByComparingTo("250");
            assertThat(d.evidence()).contains("Tổng: 00:30", "Bước 1: 01:00", "Bước 2: 02:00");
            assertThat(d.message()).contains("Bột mì", "250 g", "bước 1: 150");
        });
    }

    @Test
    void sanitize_totalAboveEstimatedSteps_shouldKeepTotalAndBlameAi() {
        RawExtractedRecipe raw = recipe(true, null, null, null,
                List.of(ingredient("i1", "200", "STATED")),
                List.of(step(1, 10, "STATED", "PREPARATION", stated("i1", "100")),
                        step(2, 5, "STATED", "PREPARATION",
                                new IngredientRef("i1", new BigDecimal("50"), "ESTIMATED", null))));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.ingredients().getFirst().quantity()).isEqualByComparingTo("200");
        assertThat(result.discrepancies()).singleElement().satisfies(d -> {
            assertThat(d.cause()).isEqualTo(ExtractionDiscrepancyCause.AI_ESTIMATE);
            assertThat(d.computedValue()).isEqualByComparingTo("150");
        });
    }

    @Test
    void sanitize_exactMatchWithDifferentScale_shouldNotReportDiscrepancy() {
        RawExtractedRecipe raw = recipe(true, 15, null, 15,
                List.of(ingredient("i1", "150.00", "STATED")),
                List.of(step(1, 10, "STATED", "PREPARATION", stated("i1", "100")),
                        step(2, 5, "STATED", "PREPARATION", stated("i1", "50"))));

        assertThat(sanitizer.sanitize(raw).discrepancies()).isEmpty();
    }

    @Test
    void sanitize_ingredientInOneStepWithoutQuantity_shouldUseWholeAmount() {
        RawExtractedRecipe raw = recipe(true, null, null, null,
                List.of(ingredient("i1", "200", "STATED")),
                List.of(step(1, 10, "STATED", "PREPARATION", new IngredientRef("i1", null, null, null))));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.ingredients().getFirst().quantity()).isEqualByComparingTo("200");
        assertThat(result.discrepancies()).isEmpty();
    }

    @Test
    void sanitize_ingredientSplitWithMissingQuantity_shouldReportMissingData() {
        RawExtractedRecipe raw = recipe(true, null, null, null,
                List.of(ingredient("i1", "100", "STATED")),
                List.of(step(1, 10, "STATED", "PREPARATION", stated("i1", "150")),
                        step(2, 5, "STATED", "PREPARATION", new IngredientRef("i1", null, null, null))));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.ingredients().getFirst().quantity()).isEqualByComparingTo("150");
        assertThat(result.discrepancies()).singleElement().satisfies(d -> {
            assertThat(d.type()).isEqualTo(ExtractionDiscrepancyType.MISSING_DATA);
            assertThat(d.cause()).isNull();
            assertThat(d.targetKey()).isEqualTo("i1");
            assertThat(d.message()).contains("Bước 2");
        });
    }

    @Test
    void sanitize_statedTimes_shouldBeComparedExactlyAndSavedFromSteps() {
        RawExtractedRecipe raw = new RawExtractedRecipe(true, null, "Món", null, null,
                20, "00:10 - chuẩn bị 20 phút", 30, null, 90, "00:05 - tổng 1 tiếng rưỡi", null,
                List.of(), List.of(),
                List.of(step(1, 10, "STATED", "PREPARATION"),
                        step(2, 60, "STATED", "PREPARATION"),
                        step(3, 30, "ESTIMATED", "COOKING")), null, null, null, null, null, null, null, null);

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.prepTimeMinutes()).isEqualTo(70);
        assertThat(result.cookTimeMinutes()).isEqualTo(30);
        assertThat(result.discrepancies()).extracting(ExtractedRecipe.Discrepancy::type)
                .containsExactly(ExtractionDiscrepancyType.PREP_TIME, ExtractionDiscrepancyType.TOTAL_TIME);
        ExtractedRecipe.Discrepancy prep = result.discrepancies().get(0);
        assertThat(prep.cause()).isEqualTo(ExtractionDiscrepancyCause.VIDEO_INCONSISTENT);
        assertThat(prep.statedValue()).isEqualByComparingTo("20");
        assertThat(prep.computedValue()).isEqualByComparingTo("70");
        assertThat(prep.evidence()).startsWith("Video: 00:10");
        assertThat(prep.message()).contains("bước 2: 60", "Đã lưu 70 phút");
        ExtractedRecipe.Discrepancy total = result.discrepancies().get(1);
        assertThat(total.cause()).isEqualTo(ExtractionDiscrepancyCause.AI_ESTIMATE);
        assertThat(total.computedValue()).isEqualByComparingTo("100");
    }

    @Test
    void sanitize_missingStepDuration_shouldSkipComparisonOfThatTypeOnly() {
        RawExtractedRecipe raw = recipe(true, 99, 15, 99,
                List.of(), List.of(step(1, null, null, "PREPARATION"), step(2, 20, "STATED", "COOKING")));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.prepTimeMinutes()).isNull();
        assertThat(result.cookTimeMinutes()).isEqualTo(20);
        assertThat(result.discrepancies()).extracting(ExtractedRecipe.Discrepancy::type)
                .containsExactly(ExtractionDiscrepancyType.MISSING_DATA, ExtractionDiscrepancyType.COOK_TIME);
        assertThat(result.discrepancies().getFirst().message()).contains("Bước 1");
    }

    @Test
    void sanitize_statedTimeWithoutStepsOfThatType_shouldBlameAi() {
        RawExtractedRecipe raw = recipe(true, 15, null, null, List.of(), List.of(step(1, 20, "STATED", "COOKING")));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.prepTimeMinutes()).isNull();
        assertThat(result.discrepancies()).singleElement().satisfies(d -> {
            assertThat(d.type()).isEqualTo(ExtractionDiscrepancyType.PREP_TIME);
            assertThat(d.cause()).isEqualTo(ExtractionDiscrepancyCause.AI_ESTIMATE);
            assertThat(d.computedValue()).isEqualByComparingTo("0");
        });
    }

    @Test
    void sanitize_noSteps_shouldUseStatedTimes() {
        RawExtractedRecipe raw = recipe(true, 15, 30, null, List.of(), List.of());

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.prepTimeMinutes()).isEqualTo(15);
        assertThat(result.cookTimeMinutes()).isEqualTo(30);
        assertThat(result.discrepancies()).isEmpty();
    }

    private static RawExtractedRecipe recipe(boolean isRecipe, Integer prep, Integer cook, Integer total,
                                             List<Ingredient> ingredients, List<Step> steps) {
        return new RawExtractedRecipe(isRecipe, null, "Món", null, null, prep, null, cook, null, total, null, 2,
                List.of(), ingredients, steps, null, null, null, null, null, null, null, null);
    }

    private static Ingredient ingredient(String key, String quantity, String source) {
        return new Ingredient(key, "Bột mì", "g", quantity == null ? null : new BigDecimal(quantity), source, null, null, null, null);
    }

    private static IngredientRef stated(String key, String quantity) {
        return new IngredientRef(key, new BigDecimal(quantity), "STATED", null);
    }

    private static Step step(int number, Integer duration, String source, String type, IngredientRef... refs) {
        return new Step(number, "Bước " + number, duration, source, null, null, type, List.of(), List.of(refs), null, null, null, null);
    }
}
