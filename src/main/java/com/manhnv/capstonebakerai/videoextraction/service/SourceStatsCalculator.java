package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeSourceStatsResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.SourceStatsBranch;
import com.manhnv.capstonebakerai.videoextraction.enums.SourceStatsLeaf;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Turns the slot counts of an extracted recipe into the source stats tree.
 * <ul>
 *     <li>Leaf: the share of each source among the leaf's slots.</li>
 *     <li>Parent: the budget-weighted average of its children that have at least one slot, so the budget of an
 *     empty child is shared among its siblings in proportion to theirs.</li>
 *     <li>Each node is rounded on its own to 1 decimal with the largest remainder method, so its 4 values add up
 *     to exactly 100; parents are computed from the unrounded values of their children.</li>
 * </ul>
 */
@Component
public class SourceStatsCalculator {

    public static final int FORMULA_VERSION = 1;

    private static final int SOURCES = 4;
    private static final BigDecimal TENTHS_IN_100 = BigDecimal.valueOf(1000);

    private final Map<SourceStatsLeaf, BigDecimal> budgets = new EnumMap<>(SourceStatsLeaf.class);

    public SourceStatsCalculator(RecipeVideoExtractionProperties properties) {
        Map<SourceStatsLeaf, BigDecimal> configured = properties.getSourceBudget() == null
                ? Map.of() : properties.getSourceBudget();
        BigDecimal total = BigDecimal.ZERO;
        for (SourceStatsLeaf leaf : SourceStatsLeaf.values()) {
            BigDecimal budget = configured.get(leaf);
            if (budget == null) {
                budget = BigDecimal.valueOf(leaf.getDefaultBudget());
            }
            if (budget.signum() < 0) {
                throw new IllegalStateException("app.recipe-video-extraction.source-budget." + leaf
                        + " must not be negative, was " + budget);
            }
            budgets.put(leaf, budget);
            total = total.add(budget);
        }
        if (total.signum() <= 0) {
            throw new IllegalStateException("app.recipe-video-extraction.source-budget must add up to more than 0");
        }
    }

    public RecipeSourceStatsResponse calculate(SourceTally tally) {
        List<Node> branches = new ArrayList<>();
        for (SourceStatsBranch branch : SourceStatsBranch.values()) {
            List<Node> leaves = Arrays.stream(SourceStatsLeaf.values())
                    .filter(leaf -> leaf.getBranch() == branch)
                    .map(leaf -> leaf(leaf, tally.of(leaf)))
                    .toList();
            branches.add(parent(branch.getKey(), leaves));
        }
        return parent("recipe", branches).toResponse(FORMULA_VERSION);
    }

    private Node leaf(SourceStatsLeaf leaf, SourceTally.Counts counts) {
        int slots = counts.total();
        double[] shares = null;
        if (slots > 0) {
            shares = new double[]{
                    100.0 * counts.stated() / slots,
                    100.0 * counts.estimated() / slots,
                    100.0 * counts.derived() / slots,
                    100.0 * counts.missing() / slots};
        }
        return new Node(leaf.getKey(), budgets.get(leaf), slots, shares, List.of());
    }

    private static Node parent(String key, List<Node> children) {
        BigDecimal budget = children.stream().map(Node::budget).reduce(BigDecimal.ZERO, BigDecimal::add);
        int slots = children.stream().mapToInt(Node::slots).sum();
        double weightSum = 0;
        double[] weighted = new double[SOURCES];
        for (Node child : children) {
            if (child.shares() == null || child.budget().signum() == 0) {
                continue;
            }
            double weight = child.budget().doubleValue();
            weightSum += weight;
            for (int i = 0; i < SOURCES; i++) {
                weighted[i] += weight * child.shares()[i];
            }
        }
        double[] shares = null;
        if (weightSum > 0) {
            shares = new double[SOURCES];
            for (int i = 0; i < SOURCES; i++) {
                shares[i] = weighted[i] / weightSum;
            }
        }
        return new Node(key, budget, slots, shares, children);
    }

    /** Rounds to 1 decimal so the values add up to exactly 100: floor every value, then hand out the missing
     * tenths to the largest remainders (earlier sources first on a tie). */
    static BigDecimal[] roundTo100(double[] shares) {
        long[] tenths = new long[SOURCES];
        double[] remainders = new double[SOURCES];
        long assigned = 0;
        for (int i = 0; i < SOURCES; i++) {
            // Cut float noise such as 249.99999999 before taking the floor.
            BigDecimal scaled = BigDecimal.valueOf(shares[i] * 10).setScale(6, RoundingMode.HALF_UP);
            BigDecimal floor = scaled.setScale(0, RoundingMode.FLOOR);
            tenths[i] = floor.longValueExact();
            remainders[i] = scaled.subtract(floor).doubleValue();
            assigned += tenths[i];
        }
        long left = TENTHS_IN_100.longValue() - assigned;
        List<Integer> order = IntStream.range(0, SOURCES).boxed()
                .sorted(Comparator.comparingDouble((Integer i) -> remainders[i]).reversed())
                .toList();
        for (int n = 0; n < left && n < SOURCES; n++) {
            tenths[order.get(n)]++;
        }
        BigDecimal[] result = new BigDecimal[SOURCES];
        for (int i = 0; i < SOURCES; i++) {
            result[i] = BigDecimal.valueOf(tenths[i], 1);
        }
        return result;
    }

    private record Node(String key, BigDecimal budget, int slots, double[] shares, List<Node> children) {

        RecipeSourceStatsResponse toResponse(Integer formulaVersion) {
            BigDecimal[] rounded = shares == null ? new BigDecimal[SOURCES] : roundTo100(shares);
            return new RecipeSourceStatsResponse(
                    formulaVersion,
                    key,
                    plain(budget),
                    slots,
                    rounded[0],
                    rounded[1],
                    rounded[2],
                    rounded[3],
                    children.stream().map(child -> child.toResponse(null)).toList());
        }

        // 20.0 -> 20, never 2E+1.
        private static BigDecimal plain(BigDecimal value) {
            BigDecimal stripped = value.stripTrailingZeros();
            return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
        }
    }
}
