package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeSourceStatsResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.InfoSource;
import com.manhnv.capstonebakerai.videoextraction.enums.SourceStatsLeaf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SourceStatsCalculatorTest {

    private final RecipeVideoExtractionProperties properties = new RecipeVideoExtractionProperties();
    private final SourceStatsCalculator calculator = new SourceStatsCalculator(properties);

    private static SourceTally.Builder tally() {
        return new SourceTally.Builder();
    }

    private static SourceTally.Builder add(SourceTally.Builder tally, SourceStatsLeaf leaf, InfoSource source, int times) {
        for (int i = 0; i < times; i++) {
            tally.add(leaf, source);
        }
        return tally;
    }

    private static RecipeSourceStatsResponse child(RecipeSourceStatsResponse node, String key) {
        return node.children().stream().filter(c -> c.key().equals(key)).findFirst().orElseThrow();
    }

    private static List<BigDecimal> values(RecipeSourceStatsResponse node) {
        return java.util.Arrays.asList(node.stated(), node.estimated(), node.derived(), node.missing());
    }

    private static BigDecimal pct(String value) {
        return new BigDecimal(value);
    }

    private static void assertAddsUpTo100Everywhere(RecipeSourceStatsResponse node) {
        if (node.stated() != null) {
            assertThat(values(node).stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                    .as(node.key()).isEqualByComparingTo("100");
        }
        node.children().forEach(SourceStatsCalculatorTest::assertAddsUpTo100Everywhere);
    }

    @Test
    @DisplayName("LeafIsTheShareOfEachSourceAmongItsSlots")
    void CalculateRecipeSourceStats_UTCID01() {
        SourceTally.Builder tally = tally();
        add(tally, SourceStatsLeaf.INGREDIENT_QUANTITY, InfoSource.STATED, 3);
        add(tally, SourceStatsLeaf.INGREDIENT_QUANTITY, InfoSource.DERIVED, 1);

        RecipeSourceStatsResponse quantity = child(child(calculator.calculate(tally.build()), "ingredients"), "quantity");

        assertThat(quantity.slots()).isEqualTo(4);
        assertThat(quantity.budget()).isEqualByComparingTo("20");
        assertThat(values(quantity)).containsExactly(pct("75.0"), pct("0.0"), pct("25.0"), pct("0.0"));
    }

    @Test
    @DisplayName("EmptyLeafAndEmptyBranchGiveTheirBudgetToSiblings")
    void CalculateRecipeSourceStats_UTCID02() {
        SourceTally.Builder tally = tally();
        tally.add(SourceStatsLeaf.TITLE, InfoSource.STATED);
        tally.add(SourceStatsLeaf.STEP_INSTRUCTION, InfoSource.ESTIMATED);

        RecipeSourceStatsResponse root = calculator.calculate(tally.build());

        // recipeInfo only has title, so it is 100% stated even though title is 3 of its 15.
        assertThat(values(child(root, "recipeInfo"))).containsExactly(pct("100.0"), pct("0.0"), pct("0.0"), pct("0.0"));
        RecipeSourceStatsResponse tools = child(root, "tools");
        assertThat(tools.slots()).isZero();
        assertThat(values(tools)).containsOnlyNulls();
        assertThat(values(child(child(root, "recipeInfo"), "servings"))).containsOnlyNulls();
        // Root: recipeInfo 15 vs steps 55; ingredients and tools are empty.
        // stated = 15 / 70 = 21.43, estimated = 55 / 70 = 78.57
        assertThat(values(root)).containsExactly(pct("21.4"), pct("78.6"), pct("0.0"), pct("0.0"));
    }

    @Test
    @DisplayName("RoundingAlwaysAddsUpTo100")
    void CalculateRecipeSourceStats_UTCID03() {
        SourceTally.Builder tally = tally();
        tally.add(SourceStatsLeaf.STEP_DURATION, InfoSource.STATED);
        tally.add(SourceStatsLeaf.STEP_DURATION, InfoSource.ESTIMATED);
        tally.add(SourceStatsLeaf.STEP_DURATION, InfoSource.DERIVED);
        add(tally, SourceStatsLeaf.TITLE, InfoSource.STATED, 1);
        add(tally, SourceStatsLeaf.SERVINGS, InfoSource.MISSING, 1);
        add(tally, SourceStatsLeaf.TOOL_QUANTITY, InfoSource.ESTIMATED, 7);
        add(tally, SourceStatsLeaf.TOOL_QUANTITY, InfoSource.STATED, 2);

        RecipeSourceStatsResponse root = calculator.calculate(tally.build());

        // 1/3 each: 33.3 + 33.3 + 33.3 = 99.9, the missing tenth goes to the first of the tied remainders.
        assertThat(values(child(child(root, "steps"), "duration")))
                .containsExactly(pct("33.4"), pct("33.3"), pct("33.3"), pct("0.0"));
        assertAddsUpTo100Everywhere(root);
    }

    @Test
    @DisplayName("MatchesHandCalculation")
    void CalculateRecipeSourceStats_UTCID04() {
        SourceTally.Builder tally = tally();
        tally.add(SourceStatsLeaf.TITLE, InfoSource.STATED);
        tally.add(SourceStatsLeaf.SERVINGS, InfoSource.MISSING);
        add(tally, SourceStatsLeaf.INGREDIENT_QUANTITY, InfoSource.STATED, 3);
        tally.add(SourceStatsLeaf.INGREDIENT_QUANTITY, InfoSource.DERIVED);
        tally.add(SourceStatsLeaf.STEP_DURATION, InfoSource.STATED);
        tally.add(SourceStatsLeaf.STEP_DURATION, InfoSource.ESTIMATED);
        add(tally, SourceStatsLeaf.STEP_INSTRUCTION, InfoSource.STATED, 2);

        RecipeSourceStatsResponse root = calculator.calculate(tally.build());

        // recipeInfo: title (3) 100% stated, servings (4) 100% missing
        //   stated = 300/7 = 42.857, missing = 400/7 = 57.143
        assertThat(values(child(root, "recipeInfo"))).containsExactly(pct("42.9"), pct("0.0"), pct("0.0"), pct("57.1"));
        // ingredients: only quantity -> 75 stated, 25 derived
        assertThat(values(child(root, "ingredients"))).containsExactly(pct("75.0"), pct("0.0"), pct("25.0"), pct("0.0"));
        // steps: duration (15) 50/50, instruction (15) 100 stated -> 75 stated, 25 estimated
        assertThat(values(child(root, "steps"))).containsExactly(pct("75.0"), pct("25.0"), pct("0.0"), pct("0.0"));
        // root over recipeInfo 15, ingredients 25, steps 55 (tools empty), total 95:
        //   stated    = (15 × 42.857 + 25 × 75 + 55 × 75) / 95 = 69.925
        //   estimated = (55 × 25) / 95                         = 14.474
        //   derived   = (25 × 25) / 95                         =  6.579
        //   missing   = (15 × 57.143) / 95                     =  9.023
        // tenths floor to 699 + 144 + 65 + 90 = 998; the 2 left go to derived (.789) and estimated (.737).
        assertThat(values(root)).containsExactly(pct("69.9"), pct("14.5"), pct("6.6"), pct("9.0"));
        assertThat(root.formulaVersion()).isEqualTo(1);
        assertThat(root.budget()).isEqualByComparingTo("100");
        assertThat(root.slots()).isEqualTo(10);
        assertThat(root.children()).extracting(RecipeSourceStatsResponse::key)
                .containsExactly("recipeInfo", "ingredients", "tools", "steps");
        assertThat(child(root, "steps").formulaVersion()).isNull();
    }

    @Test
    @DisplayName("BudgetsComeFromConfiguration")
    void CalculateRecipeSourceStats_UTCID05() {
        properties.setSourceBudget(Map.of(SourceStatsLeaf.TITLE, BigDecimal.ZERO, SourceStatsLeaf.SERVINGS, BigDecimal.ONE));
        SourceStatsCalculator configured = new SourceStatsCalculator(properties);
        SourceTally.Builder tally = tally();
        tally.add(SourceStatsLeaf.TITLE, InfoSource.STATED);
        tally.add(SourceStatsLeaf.SERVINGS, InfoSource.MISSING);

        RecipeSourceStatsResponse recipeInfo = child(configured.calculate(tally.build()), "recipeInfo");

        // title weighs 0 now, so only servings counts; leaves not configured keep their default.
        assertThat(values(recipeInfo)).containsExactly(pct("0.0"), pct("0.0"), pct("0.0"), pct("100.0"));
        assertThat(recipeInfo.budget()).isEqualByComparingTo("9"); // 0 + 2 + 2 + 1 + 4
    }

    @Test
    @DisplayName("RejectsNegativeOrZeroBudgets")
    void CalculateRecipeSourceStats_UTCID06() {
        properties.setSourceBudget(Map.of(SourceStatsLeaf.TITLE, new BigDecimal("-1")));
        assertThatThrownBy(() -> new SourceStatsCalculator(properties)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TITLE");

        Map<SourceStatsLeaf, BigDecimal> zeros = new java.util.EnumMap<>(SourceStatsLeaf.class);
        for (SourceStatsLeaf leaf : SourceStatsLeaf.values()) {
            zeros.put(leaf, BigDecimal.ZERO);
        }
        properties.setSourceBudget(zeros);
        assertThatThrownBy(() -> new SourceStatsCalculator(properties)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void SurvivesTheJsonColumn() {
        SourceTally.Builder tally = tally();
        tally.add(SourceStatsLeaf.TITLE, InfoSource.STATED);
        tally.add(SourceStatsLeaf.STEP_DURATION, InfoSource.MISSING);
        RecipeSourceStatsResponse stats = calculator.calculate(tally.build());
        SourceStatsJson json = new SourceStatsJson(JsonMapper.builder().build());

        String stored = json.write(stats);

        assertThat(json.read(stored)).isEqualTo(stats);
        assertThat(stored).startsWith("{\"formulaVersion\":1,\"key\":\"recipe\",\"budget\":100,");
        // formulaVersion only on the root
        assertThat(stored.split("formulaVersion", -1)).hasSize(2);
        assertThat(json.read(null)).isNull();
        assertThat(json.read("not json")).isNull();
    }

    @Test
    void LargestRemainderHandsOutMissingTenths() {
        List<BigDecimal> rounded = new ArrayList<>(List.of(SourceStatsCalculator.roundTo100(
                new double[]{100.0 / 7 * 2, 100.0 / 7 * 2, 100.0 / 7 * 2, 100.0 / 7})));
        // 28.571 × 3 + 14.286: floors 285 × 3 + 142 = 997; the 3 tenths go to the largest remainders:
        // .857 (the last), then the first two .714 ones.
        assertThat(rounded).containsExactly(pct("28.6"), pct("28.6"), pct("28.5"), pct("14.3"));
    }
}
