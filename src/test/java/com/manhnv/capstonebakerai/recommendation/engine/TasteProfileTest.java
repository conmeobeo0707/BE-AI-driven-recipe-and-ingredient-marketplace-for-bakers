package com.manhnv.capstonebakerai.recommendation.engine;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.CustomerData;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.RecipeItem;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.Signal;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.Snapshot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.manhnv.capstonebakerai.recommendation.engine.RecommendationFixtures.*;
import static org.assertj.core.api.Assertions.*;

/**
 * Unit test cases for TasteProfile.build (what one customer likes, learned from their own signals).
 * Points: view +1 (max 3 per recipe), bookmark +4, rating 5/4/3/2/1 -> +4/+2/0/-2/-4, half-life 30 days,
 * only the last 180 days and 500 signals count. UTCID numbers match sheet "BuildTasteProfile" in Report5_Unit Test.
 */
public class TasteProfileTest {

    private final UUID an = id(1);
    private final UUID flour = id(100);
    private final UUID matcha = id(101);
    private final UUID yeast = id(102);
    private final UUID matchaCake = id(10);
    private final UUID plainCake = id(11);
    private final UUID bread = id(12);
    private final List<RecipeItem> recipes = new ArrayList<>(List.of(
            recipe(matchaCake, CAKE, DifficultyEnum.EASY, Map.of(flour, "Bột mì", matcha, "Bột matcha")),
            recipe(plainCake, CAKE, DifficultyEnum.MEDIUM, Map.of(flour, "Bột mì")),
            recipe(bread, BREAD, DifficultyEnum.HARD, Map.of(flour, "Bột mì", yeast, "Men nở"))));

    private TasteProfile build(List<Signal> signals) {
        Snapshot snapshot = snapshot(recipes, signals);
        return TasteProfile.build(snapshot.customer(an), snapshot, NOW);
    }

    // UTCID01
    @Test
    void bookmarkToday_shouldAddFourPointsToIngredientsCategoryAndDifficulty() {
        Snapshot snapshot = snapshot(recipes, List.of(bookmark(an, matchaCake, NOW)));
        TasteProfile taste = TasteProfile.build(snapshot.customer(an), snapshot, NOW);

        assertThat(taste.ingredients().get(matcha)).isCloseTo(4 * snapshot.rarity(matcha), within(1e-9));
        assertThat(taste.ingredients().get(flour)).isCloseTo(4 * snapshot.rarity(flour), within(1e-9));
        assertThat(taste.ingredientNorm()).isCloseTo(Math.hypot(4 * snapshot.rarity(matcha), 4 * snapshot.rarity(flour)), within(1e-9));
        assertThat(taste.categories()).containsEntry(CAKE, 4.0);
        assertThat(taste.maxCategory()).isEqualTo(4.0);
        assertThat(taste.difficulties()).containsEntry(DifficultyEnum.EASY, 4.0);
        assertThat(taste.maxDifficulty()).isEqualTo(4.0);
        assertThat(taste.excludedRecipes()).containsExactly(matchaCake);
        assertThat(taste.recentLikes()).containsExactly(matchaCake);
        assertThat(taste.hasHistory()).isTrue();
    }

    // UTCID02
    @Test
    void points_shouldHalveEveryThirtyDays() {
        TasteProfile taste = build(List.of(bookmark(an, matchaCake, daysAgo(30)), bookmark(an, bread, daysAgo(60))));

        assertThat(taste.categories().get(CAKE)).isCloseTo(2.0, within(1e-9));
        assertThat(taste.categories().get(BREAD)).isCloseTo(1.0, within(1e-9));
    }

    // UTCID03
    @Test
    void manyViewsOfOneRecipe_shouldCountAtMostThreePoints() {
        List<Signal> views = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            views.add(view(an, matchaCake, NOW));
        }

        TasteProfile taste = build(views);

        assertThat(taste.categories().get(CAKE)).isEqualTo(3.0);
        assertThat(taste.excludedRecipes()).isEmpty();
        assertThat(taste.recentLikes()).isEmpty();
        assertThat(taste.hasHistory()).isTrue();
    }

    // UTCID04
    @Test
    void oneStarRating_shouldGiveNegativeTasteAndExcludeTheRecipe() {
        TasteProfile taste = build(List.of(rating(an, bread, 1, NOW)));

        assertThat(taste.categories()).containsEntry(BREAD, -4.0);
        assertThat(taste.maxCategory()).isZero();
        assertThat(taste.ingredients().get(yeast)).isNegative();
        assertThat(taste.ingredientNorm()).isZero();          // only the positive part counts
        assertThat(taste.difficulties()).isEmpty();           // disliked difficulty is not learned
        assertThat(taste.excludedRecipes()).containsExactly(bread);
        assertThat(taste.recentLikes()).isEmpty();
    }

    // UTCID05
    @Test
    void ratingPoints_shouldMapStarsToPoints() {
        assertThat(List.of(5, 4, 3, 2, 1, 0).stream().map(TasteProfile::ratingPoints).toList())
                .containsExactly(4.0, 2.0, 0.0, -2.0, -4.0, 0.0);
    }

    // UTCID06
    @Test
    void signalOlderThan180Days_shouldNotCountButStillExcludeAndLike() {
        TasteProfile taste = build(List.of(bookmark(an, matchaCake, daysAgo(181))));

        assertThat(taste.categories()).isEmpty();
        assertThat(taste.hasHistory()).isFalse();
        assertThat(taste.excludedRecipes()).containsExactly(matchaCake);
        assertThat(taste.recentLikes()).containsExactly(matchaCake);
    }

    // UTCID07
    @Test
    void signalExactly180DaysOld_shouldStillCount() {
        TasteProfile taste = build(List.of(bookmark(an, matchaCake, daysAgo(180))));

        assertThat(taste.hasHistory()).isTrue();
        assertThat(taste.categories().get(CAKE)).isCloseTo(4 * Math.pow(0.5, 6), within(1e-9));
    }

    // UTCID08
    @Test
    void recipeNoLongerPublished_shouldGiveNoTaste() {
        TasteProfile taste = build(List.of(bookmark(an, id(999), NOW)));

        assertThat(taste.hasHistory()).isFalse();
        assertThat(taste.ingredients()).isEmpty();
        assertThat(taste.excludedRecipes()).containsExactly(id(999));
    }

    // UTCID09
    @Test
    void noSignals_shouldGiveAnEmptyProfile() {
        TasteProfile taste = TasteProfile.build(new CustomerData(an, null, Set.of(), List.of()), snapshot(recipes, List.of()), NOW);

        assertThat(taste.hasHistory()).isFalse();
        assertThat(taste.ingredientNorm()).isZero();
        assertThat(taste.maxCategory()).isZero();
        assertThat(taste.maxDifficulty()).isZero();
        assertThat(taste.excludedRecipes()).isEmpty();
        assertThat(taste.recentLikes()).isEmpty();
    }

    // UTCID10
    @Test
    void moreThanTwentyLikes_shouldKeepTheTwentyNewest() {
        List<Signal> signals = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            UUID recipeId = id(200 + i);
            recipes.add(recipe(recipeId, CAKE));
            signals.add(bookmark(an, recipeId, daysAgo(25 - i)));   // recipe 224 is the newest
        }

        TasteProfile taste = build(signals);

        assertThat(taste.recentLikes()).hasSize(20);
        assertThat(taste.recentLikes().get(0)).isEqualTo(id(224));
        assertThat(taste.recentLikes().get(19)).isEqualTo(id(205));
        assertThat(taste.excludedRecipes()).hasSize(25);
    }

    // UTCID11
    @Test
    void moreThan500Signals_shouldOnlyCountTheNewest500() {
        List<Signal> signals = new ArrayList<>();
        signals.add(bookmark(an, bread, daysAgo(10)));          // the 501st newest signal
        for (int i = 0; i < 500; i++) {
            signals.add(view(an, matchaCake, daysAgo(1)));
        }

        TasteProfile taste = build(signals);

        assertThat(taste.categories()).containsOnlyKeys(CAKE);
        assertThat(taste.excludedRecipes()).containsExactly(bread);
    }

    // UTCID12
    @Test
    void recipeWithoutCategoryOrDifficulty_shouldOnlyTeachIngredients() {
        recipes.add(new RecipeItem(id(13), "Bánh lạ", null, null, null, LONG_AGO, Map.of(matcha, "Bột matcha")));

        TasteProfile taste = build(List.of(bookmark(an, id(13), NOW)));

        assertThat(taste.ingredients()).containsOnlyKeys(matcha);
        assertThat(taste.categories()).isEmpty();
        assertThat(taste.difficulties()).isEmpty();
        assertThat(taste.hasHistory()).isTrue();
    }
}
