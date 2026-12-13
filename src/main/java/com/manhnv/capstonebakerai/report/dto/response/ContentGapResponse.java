package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ContentGapResponse(
        List<Category> categories,
        List<KeyCount> customersBySkill,
        List<KeyCount> recipesByDifficulty
) {
    /** id and name are null for recipes without a category. */
    public record Category(UUID id, String name, long recipes, long views, BigDecimal viewsPerRecipe) {
    }

    public record KeyCount(String key, long count) {
    }
}
