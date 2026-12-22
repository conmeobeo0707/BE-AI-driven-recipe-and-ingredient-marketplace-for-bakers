package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Evidence;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Ingredient;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.IngredientRef;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.InstructionSource;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Step;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.Tool;
import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe.ToolRef;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.EvidenceChannel;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceField;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceType;
import com.manhnv.capstonebakerai.videoextraction.enums.QualityWarningType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class ExtractedRecipeSanitizerTest {

    private final ExtractedRecipeSanitizer sanitizer = RecipeVideoExtractionJobFixture.sanitizer();

    @Test
    void sanitize_notRecipe_shouldKeepEveryFieldNullOrEmpty() {
        ExtractedRecipe result = sanitizer.sanitize(new RawExtractedRecipe(null, null, false, null, "Món", null, null, 1, 2, null,
                2, null, null, List.of(), List.of(), List.of()));

        assertThat(result).isEqualTo(ExtractedRecipe.notRecipe());
        assertThat(result.quality()).isNull();
    }

    @Test
    void sanitize_steps_shouldReferenceOnlyKnownKeysAndBeRenumbered() {
        RawExtractedRecipe raw = new RawExtractedRecipe(null, null, true, " Bánh mì ", "  Bánh mì chảo ", "Ngon", "medium",
                null, null, null, 0, null, null,
                List.of(new Tool("t1", "Chảo", BigDecimal.ONE, " chống dính "), new Tool("t1", "Tô", null, null),
                        new Tool("t3", " ", null, null)),
                List.of(new Ingredient("i1", "Hành tím", "g", new BigDecimal("20"), "STATED", said("20 g"), "băm nhỏ"),
                        new Ingredient(null, "Trứng", "quả", new BigDecimal("-2"), null, null, "  ")),
                List.of(new Step(5, "Chiên trứng", null, 10, "STATED", said("10 phút"), null, "COOKING",
                                List.of(new ToolRef("t1", null), new ToolRef("t9", null)),
                                List.of(ref("i1", "20", "g"), ref("i1", null, null), ref("missing", null, null))),
                        step(2, 5, "PREPARATION"),
                        new Step(3, "  ", null, 7, null, null, null, "COOKING", null, null),
                        new Step(4, "Trộn", null, null, null, null, null, "unknown", null, null)));

        ExtractedRecipe result = sanitizer.sanitize(raw);

        assertThat(result.title()).isEqualTo("Bánh mì chảo");
        assertThat(result.difficulty()).isEqualTo(DifficultyEnum.MEDIUM);
        assertThat(result.servings()).isNull();
        assertThat(result.tools()).extracting(ExtractedRecipe.Tool::key).containsExactly("t1", "t2");
        assertThat(result.ingredients()).extracting(ExtractedRecipe.Ingredient::key).containsExactly("i1", "i2");
        assertThat(result.ingredients().get(1).quantity()).isNull();
        assertThat(result.steps()).extracting(ExtractedRecipe.Step::instruction)
                .containsExactly("Bước 2", "Trộn", "Chiên trứng");
        assertThat(result.steps().get(1).recipeStepType()).isEqualTo(RecipeStepType.COOKING);
        ExtractedRecipe.Step fry = result.steps().get(2);
        assertThat(fry.tools()).extracting(ExtractedRecipe.ItemRef::key).containsExactly("t1");
        assertThat(fry.ingredients()).containsExactly(new ExtractedRecipe.ItemRef("i1", new BigDecimal("20"), null));
    }

    // ---- Ingredient totals ----

    @Test
    void total_matchesSteps_shouldKeepItWithoutWarning() {
        ExtractedRecipe result = sanitize(List.of(stated("i1", "Đường", "150.00", "g")),
                use(1, ref("i1", "0.1", "kg")), use(2, ref("i1", "50", "g")));

        assertQuantity(result, "150", "g");
        assertThat(result.steps().getFirst().ingredients().getFirst().quantity()).isEqualByComparingTo("100");
        assertThat(result.quality().warnings()).isEmpty();
        assertThat(sources(result, QualitySourceField.STEP_INGREDIENT_QUANTITY)).hasSize(2);
    }

    @Test
    void total_statedAndDiffersFromSteps_shouldKeepVideoTotalAndWarn() {
        ExtractedRecipe result = sanitize(List.of(stated("i1", "Đường", "100", "g")),
                use(1, ref("i1", "70", "g")), use(2, ref("i1", "50", "g")));

        assertQuantity(result, "100", "g");
        assertWarning(result, QualityWarningType.MISMATCH, "i1", List.of(1, 2),
                "Đường: video nói tổng 100 g nhưng các bước cộng lại 120 g. Đã lưu 100 g, hãy kiểm tra lại.");
    }

    @Test
    void total_estimatedAndStepsStated_shouldTakeSteps() {
        ExtractedRecipe result = sanitize(List.of(
                        new Ingredient("i1", "Đường", "g", new BigDecimal("100"), "ESTIMATED", List.of(), null)),
                use(1, ref("i1", "70", "g")), use(2, ref("i1", "50", "g")));

        assertQuantity(result, "120", "g");
        assertThat(result.quality().warnings().getFirst().type()).isEqualTo(QualityWarningType.MISMATCH);
        assertThat(sources(result, QualitySourceField.INGREDIENT_QUANTITY)).isEmpty();
    }

    @Test
    void total_unitCannotBeConverted_shouldKeepTotalAndPutStepAmountInNote() {
        ExtractedRecipe result = sanitize(List.of(stated("i1", "Bột mì", "250", "g")),
                use(1, ref("i1", "2", "chén")), use(2, ref("i1", "50", "g")));

        assertQuantity(result, "250", "g");
        assertThat(result.steps().getFirst().ingredients())
                .containsExactly(new ExtractedRecipe.ItemRef("i1", null, "2 chén"));
        assertThat(result.quality().warnings()).singleElement().satisfies(warning -> {
            assertThat(warning.type()).isEqualTo(QualityWarningType.UNIT_MISMATCH);
            assertThat(warning.steps()).containsExactly(1);
        });
    }

    @Test
    void total_missingAndAllStepsKnown_shouldAddUpStepsWithoutWarning() {
        ExtractedRecipe result = sanitize(List.of(unknown("i1", "Đường")),
                use(1, ref("i1", "15", "g")), use(2, ref("i1", "100", "g")));

        assertQuantity(result, "115", "g");
        assertThat(result.quality().warnings()).isEmpty();
        assertThat(sources(result, QualitySourceField.INGREDIENT_QUANTITY)).isEmpty();
        assertThat(result.quality().summary().missing()).isZero();
    }

    @Test
    void total_missingAndOneStepUnknown_shouldStayEmptyAndWarn() {
        ExtractedRecipe result = sanitize(List.of(unknown("i1", "Dầu ăn")),
                use(1, ref("i1", "1", "muỗng canh")), use(2, ref("i1", null, null)));

        assertQuantity(result, null, "muỗng canh");
        assertWarning(result, QualityWarningType.MISSING, "i1", List.of(2),
                "Dầu ăn: video không nói rõ lượng ở bước 2 nên chưa có tổng.");
        assertThat(result.quality().summary().missing()).isEqualTo(2);
    }

    @Test
    void total_missingAndUsedOnceWithKnownAmount_shouldTakeThatAmountAndItsSource() {
        ExtractedRecipe result = sanitize(List.of(unknown("i1", "Bơ")), use(1, ref("i1", "50", "g")));

        assertQuantity(result, "50", "g");
        assertThat(result.quality().warnings()).isEmpty();
        assertThat(sources(result, QualitySourceField.INGREDIENT_QUANTITY)).singleElement()
                .satisfies(source -> assertThat(source.source()).isEqualTo(QualitySourceType.FROM_VIDEO));
        assertThat(sources(result, QualitySourceField.STEP_INGREDIENT_QUANTITY)).isEmpty();
    }

    @Test
    void total_usedOnceWithoutStepAmount_shouldMeanWholeAmount() {
        ExtractedRecipe result = sanitize(List.of(stated("i1", "Bơ", "50", "g")), use(1, ref("i1", null, null)));

        assertQuantity(result, "50", "g");
        assertThat(result.quality().warnings()).isEmpty();
        assertThat(result.quality().summary().missing()).isZero();
    }

    @Test
    void ingredient_repeatedInOneStep_shouldBeAddedUp() {
        ExtractedRecipe result = sanitize(List.of(unknown("i1", "Đường")),
                use(1, ref("i1", "20", "g"), ref("i1", "30", "g")));

        assertQuantity(result, "50", "g");
        assertThat(result.steps().getFirst().ingredients())
                .containsExactly(new ExtractedRecipe.ItemRef("i1", new BigDecimal("50"), null));
    }

    @Test
    void ingredient_listedTwice_shouldBeMergedAndKeepTheAmountOfEachStep() {
        ExtractedRecipe result = sanitize(List.of(stated("i1", "Đường", "15", "g"), stated("i2", "đường", "100", "g")),
                use(1, ref("i1", null, null)), use(2, ref("i2", "100", "g")));

        assertThat(result.ingredients()).hasSize(1);
        assertQuantity(result, "115", "g");
        assertThat(result.steps()).extracting(step -> step.ingredients().getFirst())
                .containsExactly(new ExtractedRecipe.ItemRef("i1", new BigDecimal("15"), null),
                        new ExtractedRecipe.ItemRef("i1", new BigDecimal("100"), null));
        assertThat(result.quality().warnings()).isEmpty();
    }

    // ---- What is only seen ----

    @Test
    void amount_spoonOnlySeen_shouldBeKeptAsEstimate() {
        ExtractedRecipe result = sanitize(List.of(new Ingredient("i1", "Muối", "muỗng cà phê", BigDecimal.ONE, "STATED",
                List.of(new Evidence("VISUAL", "00:31", "múc 1 muỗng")), null)), use(1, ref("i1", null, null)));

        assertQuantity(result, "1", "muỗng cà phê");
        assertWarning(result, QualityWarningType.ESTIMATED, "i1", List.of(1),
                "Muối: video không nói rõ lượng, 1 muỗng cà phê là do AI ước lượng.");
    }

    @Test
    void amount_gramsGuessedFromPicture_shouldBeDropped() {
        ExtractedRecipe result = sanitize(List.of(new Ingredient("i1", "Bột mì", "g", new BigDecimal("300"), "ESTIMATED",
                List.of(new Evidence("VISUAL", "00:20", "đổ bột vào tô")), null)), use(1, ref("i1", null, null)));

        assertQuantity(result, null, "g");
        assertThat(result.quality().warnings().getFirst().type()).isEqualTo(QualityWarningType.MISSING);
    }

    @Test
    void amount_eggsCountedOnScreen_shouldBeFromVideo() {
        ExtractedRecipe result = sanitize(List.of(new Ingredient("i1", "Trứng", "quả", BigDecimal.TWO, "STATED",
                List.of(new Evidence("VISUAL", "00:35", "đập 2 quả trứng")), null)), use(1, ref("i1", null, null)));

        assertThat(sources(result, QualitySourceField.INGREDIENT_QUANTITY).getFirst().source())
                .isEqualTo(QualitySourceType.FROM_VIDEO);
        assertThat(result.quality().warnings()).isEmpty();
    }

    // ---- Evidence ----

    @Test
    void evidence_tooManyOrInvalid_shouldKeepOnePerChannelAndAtMostTwo() {
        ExtractedRecipe result = sanitize(List.of(new Ingredient("i1", "Đường", "g", new BigDecimal("100"), "STATED",
                List.of(new Evidence("SMELL", "00:01", "x"), new Evidence("SPEECH", "lúc đầu", "x"),
                        new Evidence("SPEECH", "5:55", "a".repeat(100)), new Evidence("SPEECH", "06:00", "lặp"),
                        new Evidence("ON_SCREEN_TEXT", "1:02:03", "100g"), new Evidence("VISUAL", "00:10", "thừa")), null)),
                use(1, ref("i1", null, null)));

        assertThat(sources(result, QualitySourceField.INGREDIENT_QUANTITY).getFirst().evidence()).containsExactly(
                new RecipeQualityResponse.Evidence(EvidenceChannel.SPEECH, "05:55", "a".repeat(80)),
                new RecipeQualityResponse.Evidence(EvidenceChannel.ON_SCREEN_TEXT, "62:03", "100g"));
    }

    @Test
    void evidence_statedWithoutAnyMoment_shouldCountAsEstimated() {
        ExtractedRecipe result = sanitize(List.of(new Ingredient("i1", "Đường", "g", new BigDecimal("100"), "STATED",
                List.of(), null)), use(1, ref("i1", null, null)));

        assertThat(result.quality().warnings().getFirst().type()).isEqualTo(QualityWarningType.ESTIMATED);
    }

    @Test
    void instructionSource_shouldBeOneRangePerStep() {
        ExtractedRecipe result = sanitizer.sanitize(recipe(null, null, null, List.of(), List.of(
                instruction(1, new InstructionSource(List.of("SPEECH", "VISUAL", "SPEECH"), "05:55", "07:44")),
                instruction(2, new InstructionSource(List.of("SPEECH"), "08:00", "07:00")),
                instruction(3, null))));

        assertThat(sources(result, QualitySourceField.STEP_INSTRUCTION))
                .extracting(RecipeQualityResponse.Source::source, RecipeQualityResponse.Source::channels,
                        RecipeQualityResponse.Source::from, RecipeQualityResponse.Source::to)
                .containsExactly(
                        tuple(QualitySourceType.FROM_VIDEO, List.of(EvidenceChannel.SPEECH, EvidenceChannel.VISUAL), "05:55", "07:44"),
                        tuple(QualitySourceType.FROM_VIDEO, List.of(EvidenceChannel.SPEECH), "08:00", null),
                        tuple(QualitySourceType.ESTIMATED, null, null, null));
    }

    @Test
    void evidence_channelTheVideoDoesNotHave_shouldBeRemoved() {
        List<Ingredient> sugar = List.of(new Ingredient("i1", "Đường", "g", new BigDecimal("15"), "STATED",
                List.of(new Evidence("SPEECH", "00:22", "15 g đường"), new Evidence("VISUAL", "00:22", "đổ đường")), null));
        List<Step> steps = List.of(instruction(1, new InstructionSource(List.of("SPEECH", "VISUAL"), "00:18", "01:41")));

        ExtractedRecipe black = sanitizer.sanitize(new RawExtractedRecipe(false, true, true, null, "Món", null, null,
                null, null, null, null, null, null, null, sugar, steps));
        ExtractedRecipe silent = sanitizer.sanitize(new RawExtractedRecipe(true, false, true, null, "Món", null, null,
                null, null, null, null, null, null, null, sugar, steps));

        assertThat(sources(black, QualitySourceField.STEP_INSTRUCTION).getFirst().channels())
                .containsExactly(EvidenceChannel.SPEECH);
        assertThat(sources(black, QualitySourceField.INGREDIENT_QUANTITY).getFirst().evidence())
                .extracting(RecipeQualityResponse.Evidence::channel).containsExactly(EvidenceChannel.SPEECH);
        assertThat(sources(silent, QualitySourceField.STEP_INSTRUCTION).getFirst().channels())
                .containsExactly(EvidenceChannel.VISUAL);
    }

    // ---- Times ----

    @Test
    void times_allStepsKnown_shouldBeAddedUpAndOnlyTotalCompared() {
        ExtractedRecipe result = sanitizer.sanitize(recipe(20, 30, 90, List.of(), List.of(
                step(1, 10, "PREPARATION"), step(2, 60, "PREPARATION"), step(3, 30, "COOKING"))));

        assertThat(result.prepTimeMinutes()).isEqualTo(70);
        assertThat(result.cookTimeMinutes()).isEqualTo(30);
        assertWarning(result, QualityWarningType.MISMATCH, null, null,
                "Video nói tổng thời gian 90 phút nhưng các bước cộng lại 100 phút. Đã lưu theo các bước, hãy kiểm tra lại.");
    }

    @Test
    void times_someStepsUnknown_shouldUseVideoFigureOrStayEmpty() {
        ExtractedRecipe result = sanitizer.sanitize(recipe(20, null, 99, List.of(), List.of(
                step(1, 10, "PREPARATION"), step(2, null, "PREPARATION"), step(3, 30, "COOKING"), step(4, null, "COOKING"))));

        assertThat(result.prepTimeMinutes()).isEqualTo(20);
        assertThat(result.cookTimeMinutes()).isNull();
        assertWarning(result, QualityWarningType.MISSING, null, List.of(2, 4),
                "Video không nói thời gian của bước 2, 4 nên chưa có thời gian nấu.");
    }

    @Test
    void times_onlySeenDuration_shouldBeEstimated() {
        ExtractedRecipe result = sanitizer.sanitize(recipe(null, null, null, List.of(), List.of(
                new Step(1, "Nhồi", null, 3, "STATED", List.of(new Evidence("VISUAL", "00:53", "nhồi bột")), null,
                        "PREPARATION", null, null))));

        assertWarning(result, QualityWarningType.ESTIMATED, null, List.of(1),
                "Thời gian của bước 1 là do AI ước lượng.");
    }

    private ExtractedRecipe sanitize(List<Ingredient> ingredients, Step... steps) {
        return sanitizer.sanitize(recipe(null, null, null, ingredients, List.of(steps)));
    }

    private static List<RecipeQualityResponse.Source> sources(ExtractedRecipe recipe, QualitySourceField field) {
        return recipe.quality().sources().stream().filter(source -> source.field() == field).toList();
    }

    private static void assertQuantity(ExtractedRecipe recipe, String quantity, String unit) {
        ExtractedRecipe.Ingredient ingredient = recipe.ingredients().getFirst();
        assertThat(ingredient.quantity()).isEqualTo(quantity == null ? null : new BigDecimal(quantity));
        assertThat(ingredient.unit()).isEqualTo(unit);
    }

    private static void assertWarning(ExtractedRecipe recipe, QualityWarningType type, String key, List<Integer> steps,
                                      String message) {
        assertThat(recipe.quality().warnings())
                .containsExactly(new RecipeQualityResponse.Warning(type, key, null, steps, message));
    }

    private static RawExtractedRecipe recipe(Integer prep, Integer cook, Integer total, List<Ingredient> ingredients,
                                             List<Step> steps) {
        return new RawExtractedRecipe(null, null, true, null, "Món", null, null, prep, cook, total, 2, "STATED", said("2 người"),
                List.of(), ingredients, steps);
    }

    private static List<Evidence> said(String text) {
        return List.of(new Evidence("SPEECH", "00:10", text));
    }

    private static Ingredient stated(String key, String name, String quantity, String unit) {
        return new Ingredient(key, name, unit, new BigDecimal(quantity), "STATED", said(quantity + " " + unit), null);
    }

    private static Ingredient unknown(String key, String name) {
        return new Ingredient(key, name, null, null, null, List.of(), null);
    }

    private static IngredientRef ref(String key, String quantity, String unit) {
        return quantity == null ? new IngredientRef(key, null, null, null, null)
                : new IngredientRef(key, new BigDecimal(quantity), unit, "STATED", said(quantity + " " + unit));
    }

    private static Step use(int number, IngredientRef... refs) {
        return new Step(number, "Bước " + number, null, 5, "STATED", said("5 phút"), null, "PREPARATION", null,
                List.of(refs));
    }

    private static Step step(int number, Integer duration, String type) {
        return new Step(number, "Bước " + number, null, duration, "STATED", said(duration + " phút"), null, type, null, null);
    }

    private static Step instruction(int number, InstructionSource source) {
        return new Step(number, "Bước " + number, source, 5, "STATED", said("5 phút"), null, "PREPARATION", null, null);
    }
}
