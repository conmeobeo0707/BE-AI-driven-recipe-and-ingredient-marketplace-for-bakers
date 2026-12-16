package com.manhnv.capstonebakerai.videoextraction.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The leaves of the source stats tree, in output order. Each leaf counts one kind of value ("slot");
 * its default budget is its weight in the recipe score, and a branch's budget is the sum of its leaves.
 * Budgets can be changed with app.recipe-video-extraction.source-budget.&lt;leaf&gt;, e.g. step-duration=15.
 */
@Getter
@RequiredArgsConstructor
public enum SourceStatsLeaf {
    TITLE(SourceStatsBranch.RECIPE_INFO, "title", 3),
    CATEGORY_NAME(SourceStatsBranch.RECIPE_INFO, "categoryName", 2),
    DIFFICULTY(SourceStatsBranch.RECIPE_INFO, "difficulty", 2),
    SERVINGS(SourceStatsBranch.RECIPE_INFO, "servings", 4),
    RECIPE_TIMES(SourceStatsBranch.RECIPE_INFO, "times", 4),

    INGREDIENT_QUANTITY(SourceStatsBranch.INGREDIENTS, "quantity", 20),
    INGREDIENT_NOTE(SourceStatsBranch.INGREDIENTS, "note", 5),

    TOOL_QUANTITY(SourceStatsBranch.TOOLS, "quantity", 4),
    TOOL_NOTE(SourceStatsBranch.TOOLS, "note", 1),

    STEP_INGREDIENT_QUANTITY(SourceStatsBranch.STEPS, "ingredientQuantity", 20),
    STEP_DURATION(SourceStatsBranch.STEPS, "duration", 15),
    STEP_INSTRUCTION(SourceStatsBranch.STEPS, "instruction", 15),
    STEP_NOTES(SourceStatsBranch.STEPS, "notes", 3),
    STEP_TOOL_QUANTITY(SourceStatsBranch.STEPS, "toolQuantity", 2);

    private final SourceStatsBranch branch;
    private final String key;
    private final int defaultBudget;
}
