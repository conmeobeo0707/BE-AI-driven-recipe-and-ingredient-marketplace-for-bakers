package com.manhnv.capstonebakerai.videoextraction.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The branches under the recipe root of the source stats tree, in output order. */
@Getter
@RequiredArgsConstructor
public enum SourceStatsBranch {
    RECIPE_INFO("recipeInfo"),
    INGREDIENTS("ingredients"),
    TOOLS("tools"),
    STEPS("steps");

    private final String key;
}
