package com.manhnv.capstonebakerai.recommendation.engine;

import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.RecipeItem;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.Signal;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.SignalType;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.Snapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Small builders shared by the recommendation unit tests. Ids are fixed (new UUID(0, n)) so ordering is predictable.
 */
public final class RecommendationFixtures {

    public static final Instant NOW = Instant.parse("2026-11-25T00:00:00Z");
    public static final Instant LONG_AGO = Instant.parse("2025-01-01T00:00:00Z");

    public static final UUID CAKE = id(9001);
    public static final UUID BREAD = id(9002);
    public static final UUID COOKIE = id(9003);

    private RecommendationFixtures() {
    }

    public static UUID id(long n) {
        return new UUID(0, n);
    }

    public static Instant daysAgo(double days) {
        return NOW.minus(Duration.ofSeconds((long) (days * 86_400)));
    }

    public static RecipeItem recipe(UUID id, UUID categoryId, DifficultyEnum difficulty, Map<UUID, String> ingredients) {
        String categoryName = categoryId == null ? null
                : categoryId.equals(CAKE) ? "Bánh bông lan" : categoryId.equals(BREAD) ? "Bánh mì" : "Bánh quy";
        return new RecipeItem(id, "Recipe " + id.getLeastSignificantBits(), categoryId, categoryName, difficulty,
                LONG_AGO, ingredients);
    }

    public static RecipeItem recipe(UUID id, UUID categoryId) {
        return recipe(id, categoryId, DifficultyEnum.EASY, Map.of());
    }

    public static Signal view(UUID customer, UUID recipe, Instant at) {
        return new Signal(customer, recipe, SignalType.VIEW, 0, at);
    }

    public static Signal bookmark(UUID customer, UUID recipe, Instant at) {
        return new Signal(customer, recipe, SignalType.BOOKMARK, 0, at);
    }

    public static Signal rating(UUID customer, UUID recipe, int stars, Instant at) {
        return new Signal(customer, recipe, SignalType.RATING, stars, at);
    }

    public static Snapshot snapshot(List<RecipeItem> recipes, List<Signal> signals) {
        return snapshot(recipes, signals, Map.of(), Map.of());
    }

    public static Snapshot snapshot(List<RecipeItem> recipes, List<Signal> signals,
                                    Map<UUID, SkillLevel> skillLevels, Map<UUID, Set<UUID>> hobbies) {
        return Snapshot.of(recipes, signals, skillLevels, hobbies, skillFit(), Map.of(), NOW);
    }

    // Knowledge base table used in the tests (same shape as V41 seed).
    public static Map<SkillLevel, Map<DifficultyEnum, Double>> skillFit() {
        Map<SkillLevel, Map<DifficultyEnum, Double>> fit = new EnumMap<>(SkillLevel.class);
        fit.put(SkillLevel.BEGINNER, new EnumMap<>(Map.of(DifficultyEnum.EASY, 1.0, DifficultyEnum.MEDIUM, 0.6, DifficultyEnum.HARD, 0.2)));
        fit.put(SkillLevel.INTERMEDIATE, new EnumMap<>(Map.of(DifficultyEnum.EASY, 0.7, DifficultyEnum.MEDIUM, 1.0, DifficultyEnum.HARD, 0.6)));
        return fit;
    }
}
