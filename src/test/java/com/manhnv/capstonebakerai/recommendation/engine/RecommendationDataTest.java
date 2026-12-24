package com.manhnv.capstonebakerai.recommendation.engine;

import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.*;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.manhnv.capstonebakerai.recommendation.engine.RecommendationFixtures.*;
import static org.assertj.core.api.Assertions.*;

/**
 * Unit test cases for the data records of the recommender (RecommendationData).
 * Each nested class is one sheet in Report5_Unit Test; UTCID numbers restart in every sheet.
 */
public class RecommendationDataTest {

    private static Weights weights(double... w) {
        return Weights.fromArray(w);
    }

    /** Sheet "NormalizeTrainedWeights": Weights.normalized. */
    @Nested
    class NormalizeTrainedWeights {

        // UTCID01
        @Test
        void alreadySumToOne_shouldStayTheSame() {
            assertThat(weights(0.2, 0.1, 0.1, 0.4, 0.2).normalized()).isEqualTo(weights(0.2, 0.1, 0.1, 0.4, 0.2));
        }

        // UTCID02
        @Test
        void positiveWeights_shouldBeScaledToSumOne() {
            assertThat(weights(2, 1, 1, 0, 0).normalized()).isEqualTo(weights(0.5, 0.25, 0.25, 0, 0));
        }

        // UTCID03
        @Test
        void negativeWeight_shouldBecomeZero() {
            assertThat(weights(-1, 1, 1, 1, 1).normalized()).isEqualTo(weights(0, 0.25, 0.25, 0.25, 0.25));
        }

        // UTCID04
        @Test
        void nanAndInfinity_shouldBecomeZero() {
            assertThat(weights(Double.NaN, Double.POSITIVE_INFINITY, 1, 1, 2).normalized())
                    .isEqualTo(weights(0, 0, 0.25, 0.25, 0.5));
        }

        // UTCID05
        @Test
        void thirds_shouldBeRoundedToFourDecimals() {
            assertThat(weights(1, 1, 1, 0, 0).normalized()).isEqualTo(weights(0.3333, 0.3333, 0.3333, 0, 0));
        }

        // UTCID06
        @Test
        void nothingPositive_shouldReturnNull() {
            assertThat(weights(-1, 0, -2, 0, 0).normalized()).isNull();
        }

        // UTCID07
        @Test
        void totalAtTheThreshold_shouldReturnNull() {
            assertThat(weights(1e-9, 0, 0, 0, 0).normalized()).isNull();
            assertThat(weights(2e-9, 0, 0, 0, 0).normalized()).isEqualTo(weights(1, 0, 0, 0, 0));
        }
    }

    /** Sheet "WeightsForNewCustomer": Weights.forNewCustomer. */
    @Nested
    class WeightsForNewCustomer {

        // UTCID01
        @Test
        void defaultWeights_shouldMoveContentAndCollaborativeShareInProportion() {
            Weights result = weights(0.35, 0.20, 0.15, 0.15, 0.15).forNewCustomer();

            assertThat(result.content()).isZero();
            assertThat(result.collaborative()).isZero();
            assertThat(result.skill()).isCloseTo(0.40, within(1e-9));
            assertThat(result.hobby()).isCloseTo(0.30, within(1e-9));
            assertThat(result.quality()).isCloseTo(0.30, within(1e-9));
        }

        // UTCID02
        @Test
        void nothingToMove_shouldKeepTheWeights() {
            assertThat(weights(0, 0.5, 0, 0, 0.5).forNewCustomer()).isEqualTo(weights(0, 0.5, 0, 0, 0.5));
        }

        // UTCID03
        @Test
        void noSkillHobbyOrQuality_shouldFallBackToQualityOnly() {
            assertThat(weights(0.5, 0, 0, 0.5, 0).forNewCustomer()).isEqualTo(Weights.qualityOnly());
        }
    }

    /** Sheet "WeightedScore": Weights.score. */
    @Nested
    class WeightedScore {

        // UTCID01
        @Test
        void score_shouldBeTheSumOfWeightTimesFeature() {
            Features features = new Features(1, 0.5, 0, 0.4, 0.8);

            assertThat(weights(0.35, 0.20, 0.15, 0.15, 0.15).score(features))
                    .isCloseTo(0.35 + 0.10 + 0 + 0.06 + 0.12, within(1e-12));
        }

        // UTCID02
        @Test
        void qualityOnly_shouldUseOnlyTheQualityFeature() {
            assertThat(Weights.qualityOnly().score(new Features(1, 1, 1, 1, 0.42))).isEqualTo(0.42);
        }
    }

    /** Sheet "IsLikedSignal": Signal.liked (a bookmark or a 4-5 star rating). */
    @Nested
    class IsLikedSignal {

        private final UUID customer = id(1);
        private final UUID recipe = id(2);

        // UTCID01
        @Test
        void view_isNotALike() {
            assertThat(view(customer, recipe, NOW).liked()).isFalse();
        }

        // UTCID02
        @Test
        void bookmark_isALike() {
            assertThat(bookmark(customer, recipe, NOW).liked()).isTrue();
        }

        // UTCID03
        @Test
        void fiveStars_isALike() {
            assertThat(rating(customer, recipe, 5, NOW).liked()).isTrue();
        }

        // UTCID04
        @Test
        void fourStars_isALike() {
            assertThat(rating(customer, recipe, 4, NOW).liked()).isTrue();
        }

        // UTCID05
        @Test
        void threeStars_isNotALike() {
            assertThat(rating(customer, recipe, 3, NOW).liked()).isFalse();
        }

        // UTCID06
        @Test
        void oneStar_isNotALike() {
            assertThat(rating(customer, recipe, 1, NOW).liked()).isFalse();
        }
    }

    /** Sheet "ExcludesRecipeSignal": Signal.excludesRecipe (bookmarked or rated recipes are never recommended again). */
    @Nested
    class ExcludesRecipeSignal {

        private final UUID customer = id(1);
        private final UUID recipe = id(2);

        // UTCID01
        @Test
        void view_doesNotExclude() {
            assertThat(view(customer, recipe, NOW).excludesRecipe()).isFalse();
        }

        // UTCID02
        @Test
        void bookmark_excludes() {
            assertThat(bookmark(customer, recipe, NOW).excludesRecipe()).isTrue();
        }

        // UTCID03
        @Test
        void highRating_excludes() {
            assertThat(rating(customer, recipe, 5, NOW).excludesRecipe()).isTrue();
        }

        // UTCID04
        @Test
        void lowRating_excludesEvenThoughItIsNotALike() {
            assertThat(rating(customer, recipe, 1, NOW).excludesRecipe()).isTrue();
        }
    }

    // Views/bookmark of the cake 3 and 2 days ago, view of the bread 1 day ago; BEGINNER with one hobby.
    private static final UUID CUSTOMER = id(1);
    private static final UUID CAKE_RECIPE = id(10);
    private static final UUID BREAD_RECIPE = id(11);
    private static final CustomerData HISTORY = new CustomerData(CUSTOMER, SkillLevel.BEGINNER, Set.of(id(500)), List.of(
            view(CUSTOMER, CAKE_RECIPE, daysAgo(3)),
            bookmark(CUSTOMER, CAKE_RECIPE, daysAgo(2)),
            view(CUSTOMER, BREAD_RECIPE, daysAgo(1))));

    /** Sheet "CustomerSignalsBefore": CustomerData.before. */
    @Nested
    class CustomerSignalsBefore {

        // UTCID01
        @Test
        void cutoffAtASignal_shouldKeepOnlyStrictlyEarlierSignals() {
            CustomerData result = HISTORY.before(daysAgo(2));

            assertThat(result.signals()).containsExactly(view(CUSTOMER, CAKE_RECIPE, daysAgo(3)));
            assertThat(result.id()).isEqualTo(CUSTOMER);
            assertThat(result.skillLevel()).isEqualTo(SkillLevel.BEGINNER);
            assertThat(result.hobbyIds()).containsExactly(id(500));
        }

        // UTCID02
        @Test
        void cutoffAfterEverything_shouldKeepAllSignals() {
            assertThat(HISTORY.before(NOW).signals()).isEqualTo(HISTORY.signals());
        }

        // UTCID03
        @Test
        void cutoffBeforeEverything_shouldLeaveNoSignals() {
            assertThat(HISTORY.before(daysAgo(10)).signals()).isEmpty();
        }

        // UTCID04
        @Test
        void allergens_shouldBeKept() {
            CustomerData withAllergens = new CustomerData(CUSTOMER, null, Set.of(), HISTORY.signals(), Set.of(id(200)));

            assertThat(withAllergens.before(daysAgo(2)).allergenIds()).containsExactly(id(200));
        }

        // UTCID05
        @Test
        void vegetarianDiet_shouldBeKept() {
            CustomerData vegetarian = new CustomerData(CUSTOMER, null, Set.of(), HISTORY.signals(), Set.of(), true);

            assertThat(vegetarian.before(daysAgo(2)).vegetarian()).isTrue();
            assertThat(HISTORY.before(daysAgo(2)).vegetarian()).isFalse();
        }
    }

    /** Sheet "CustomerSignalsWithout": CustomerData.without. */
    @Nested
    class CustomerSignalsWithout {

        // UTCID01
        @Test
        void touchedRecipe_shouldDropEveryOneOfItsSignals() {
            CustomerData result = HISTORY.without(CAKE_RECIPE);

            assertThat(result.signals()).containsExactly(view(CUSTOMER, BREAD_RECIPE, daysAgo(1)));
            assertThat(result.id()).isEqualTo(CUSTOMER);
            assertThat(result.skillLevel()).isEqualTo(SkillLevel.BEGINNER);
            assertThat(result.hobbyIds()).containsExactly(id(500));
        }

        // UTCID02
        @Test
        void recipeNeverTouched_shouldKeepAllSignals() {
            assertThat(HISTORY.without(id(99)).signals()).isEqualTo(HISTORY.signals());
        }

        // UTCID03
        @Test
        void allergensAndDiet_shouldBeKept() {
            CustomerData customer = new CustomerData(CUSTOMER, null, Set.of(), HISTORY.signals(), Set.of(id(200)), true);

            CustomerData result = customer.without(CAKE_RECIPE);

            assertThat(result.allergenIds()).containsExactly(id(200));
            assertThat(result.vegetarian()).isTrue();
        }
    }

    /** Sheet "BuildRecommendationSnapshot": Snapshot.of, rarity and customer. */
    @Nested
    class BuildRecommendationSnapshot {

        private final UUID an = id(1);
        private final UUID binh = id(2);
        private final UUID cuong = id(3);
        private final UUID flour = id(100);
        private final UUID matcha = id(101);
        private final UUID hobby = id(500);
        private final List<RecipeItem> recipes = List.of(
                recipe(id(10), CAKE, DifficultyEnum.EASY, Map.of(flour, "Bột mì", matcha, "Bột matcha")),
                recipe(id(11), CAKE, DifficultyEnum.EASY, Map.of(flour, "Bột mì")),
                recipe(id(12), BREAD, DifficultyEnum.MEDIUM, Map.of(flour, "Bột mì")),
                recipe(id(13), BREAD, DifficultyEnum.HARD, Map.of(flour, "Bột mì")));

        // UTCID01
        @Test
        void signals_shouldBeSortedOldestFirstOverallAndPerCustomer() {
            Snapshot snapshot = snapshot(recipes, List.of(
                    bookmark(an, id(10), daysAgo(1)),
                    view(binh, id(11), daysAgo(5)),
                    view(an, id(10), daysAgo(3))));

            assertThat(snapshot.signals()).extracting(Signal::at).containsExactly(daysAgo(5), daysAgo(3), daysAgo(1));
            assertThat(snapshot.customer(an).signals()).extracting(Signal::at).containsExactly(daysAgo(3), daysAgo(1));
            assertThat(snapshot.recipesById().keySet()).containsExactly(id(10), id(11), id(12), id(13));
            assertThat(snapshot.loadedAt()).isEqualTo(NOW);
        }

        // UTCID02
        @Test
        void customers_shouldJoinProfileOnlyAndSignalOnlyCustomers() {
            Snapshot snapshot = snapshot(recipes, List.of(view(cuong, id(12), daysAgo(1))),
                    Map.of(an, SkillLevel.BEGINNER), Map.of(an, Set.of(hobby)));

            assertThat(snapshot.customers()).containsOnlyKeys(an, cuong);
            assertThat(snapshot.customer(an).skillLevel()).isEqualTo(SkillLevel.BEGINNER);
            assertThat(snapshot.customer(an).hobbyIds()).containsExactly(hobby);
            assertThat(snapshot.customer(an).signals()).isEmpty();
            assertThat(snapshot.customer(cuong).skillLevel()).isNull();
            assertThat(snapshot.customer(cuong).hobbyIds()).isEmpty();
            assertThat(snapshot.customer(cuong).signals()).hasSize(1);
        }

        // UTCID03
        @Test
        void rarity_shouldBeLnOfOnePlusRecipesOverRecipesUsingIt() {
            Snapshot snapshot = snapshot(recipes, List.of());

            assertThat(snapshot.rarity(flour)).isCloseTo(Math.log(2), within(1e-12));   // used by 4 of 4
            assertThat(snapshot.rarity(matcha)).isCloseTo(Math.log(5), within(1e-12));  // used by 1 of 4
            assertThat(snapshot.rarity(id(999))).isEqualTo(1.0);                         // not used any more
        }

        // UTCID04
        @Test
        void unknownCustomer_shouldGetAnEmptyProfile() {
            CustomerData unknown = snapshot(recipes, List.of()).customer(binh);

            assertThat(unknown.id()).isEqualTo(binh);
            assertThat(unknown.skillLevel()).isNull();
            assertThat(unknown.hobbyIds()).isEmpty();
            assertThat(unknown.signals()).isEmpty();
        }

        // UTCID05
        @Test
        void nothingPublished_shouldGiveAnEmptySnapshot() {
            Snapshot snapshot = snapshot(List.of(), List.of());

            assertThat(snapshot.recipes()).isEmpty();
            assertThat(snapshot.customers()).isEmpty();
            assertThat(snapshot.recipesById()).isEmpty();
            assertThat(snapshot.ingredientRarity()).isEmpty();
        }

        // UTCID06
        @Test
        void allergens_shouldBeAttachedToTheirCustomer() {
            UUID milk = id(201);
            Snapshot snapshot = Snapshot.of(recipes, List.of(view(an, id(10), daysAgo(1))), Map.of(), Map.of(),
                    Map.of(an, Set.of(milk), cuong, Set.of(milk)), skillFit(), Map.of(), NOW);

            assertThat(snapshot.customers()).containsOnlyKeys(an, cuong);
            assertThat(snapshot.customer(an).allergenIds()).containsExactly(milk);
            assertThat(snapshot.customer(cuong).allergenIds()).containsExactly(milk);
            assertThat(snapshot.customer(binh).allergenIds()).isEmpty();
        }

        // UTCID07
        @Test
        void vegetarians_shouldBeMarkedAndJoinTheCustomers() {
            Snapshot snapshot = Snapshot.of(recipes, List.of(view(an, id(10), daysAgo(1))), Map.of(), Map.of(),
                    Map.of(), Set.of(cuong), skillFit(), Map.of(), NOW);

            assertThat(snapshot.customers()).containsOnlyKeys(an, cuong);
            assertThat(snapshot.customer(cuong).vegetarian()).isTrue();
            assertThat(snapshot.customer(an).vegetarian()).isFalse();
            assertThat(snapshot.customer(binh).vegetarian()).isFalse();
        }
    }

    /** Sheet "ReplaceSnapshotRecipes": Snapshot.withRecipes (staff edited the catalog, community data kept). */
    @Nested
    class ReplaceSnapshotRecipes {

        private final UUID an = id(1);
        private final UUID cuong = id(3);
        private final Snapshot loaded = Snapshot.of(List.of(recipe(id(10), CAKE), recipe(id(11), CAKE)),
                List.of(view(an, id(10), daysAgo(2)), bookmark(an, id(11), daysAgo(1))),
                Map.of(an, SkillLevel.BEGINNER), Map.of(), Map.of(), Set.of(cuong), skillFit(), Map.of(), NOW);

        // UTCID01
        @Test
        void newCatalog_shouldReplaceRecipesAndKeepEverythingElse() {
            List<RecipeItem> edited = List.of(recipe(id(12), BREAD), recipe(id(10), CAKE));

            Snapshot current = loaded.withRecipes(edited);

            assertThat(current.recipes()).isEqualTo(edited);
            assertThat(current.recipesById().keySet()).containsExactly(id(12), id(10));
            assertThat(current.signals()).isSameAs(loaded.signals());
            assertThat(current.customers()).isSameAs(loaded.customers());
            assertThat(current.skillFit()).isSameAs(loaded.skillFit());
            assertThat(current.loadedAt()).isEqualTo(NOW);
            // The cached snapshot itself is not changed.
            assertThat(loaded.recipesById().keySet()).containsExactly(id(10), id(11));
        }

        // UTCID02
        @Test
        void recipeRetaggedNonVegetarian_shouldNoLongerSuitAVegetarian() {
            RecipeItem before = new RecipeItem(id(10), "Bánh quy sữa", CAKE, "Bánh bông lan", DifficultyEnum.EASY,
                    NOW, Map.of(), Set.of(), true);
            RecipeItem after = new RecipeItem(id(10), "Bánh quy sữa", CAKE, "Bánh bông lan", DifficultyEnum.EASY,
                    NOW, Map.of(), Set.of(), false);
            Snapshot vegetarian = loaded.withRecipes(List.of(before));

            Snapshot current = vegetarian.withRecipes(List.of(after));

            assertThat(vegetarian.customer(cuong).canEat(vegetarian.recipesById().get(id(10)))).isTrue();
            assertThat(current.customer(cuong).canEat(current.recipesById().get(id(10)))).isFalse();
        }

        // UTCID03
        @Test
        void nothingPublishedAnyMore_shouldGiveNoRecipesButKeepCustomers() {
            Snapshot current = loaded.withRecipes(List.of());

            assertThat(current.recipes()).isEmpty();
            assertThat(current.recipesById()).isEmpty();
            assertThat(current.customers()).containsOnlyKeys(an, cuong);
            assertThat(current.customer(an).signals()).hasSize(2);
        }

        // UTCID04
        @Test
        void newCatalog_shouldRecomputeIngredientRarity() {
            UUID matcha = id(101);
            RecipeItem first = recipe(id(10), CAKE, DifficultyEnum.EASY, Map.of(matcha, "Bột matcha"));
            RecipeItem second = recipe(id(11), CAKE, DifficultyEnum.EASY, Map.of(matcha, "Bột matcha"));
            Snapshot rare = loaded.withRecipes(List.of(first, recipe(id(12), BREAD)));

            Snapshot common = rare.withRecipes(List.of(first, second));

            assertThat(rare.rarity(matcha)).isCloseTo(Math.log(3), within(1e-12));     // 1 of 2 recipes
            assertThat(common.rarity(matcha)).isCloseTo(Math.log(2), within(1e-12));   // 2 of 2 recipes
        }
    }

    /** Sheet "LookupSkillFit": Snapshot.fit. */
    @Nested
    class LookupSkillFit {

        private final Snapshot snapshot = snapshot(List.of(), List.of());

        // UTCID01
        @Test
        void knownPair_shouldReturnTheTableValue() {
            assertThat(snapshot.fit(SkillLevel.BEGINNER, DifficultyEnum.EASY)).isEqualTo(1.0);
            assertThat(snapshot.fit(SkillLevel.BEGINNER, DifficultyEnum.HARD)).isEqualTo(0.2);
        }

        // UTCID02
        @Test
        void noSkillLevel_shouldBeNeutral() {
            assertThat(snapshot.fit(null, DifficultyEnum.EASY)).isEqualTo(0.5);
        }

        // UTCID03
        @Test
        void noDifficulty_shouldBeNeutral() {
            assertThat(snapshot.fit(SkillLevel.BEGINNER, null)).isEqualTo(0.5);
        }

        // UTCID04
        @Test
        void levelMissingFromTable_shouldBeNeutral() {
            assertThat(snapshot.fit(SkillLevel.ADVANCED, DifficultyEnum.HARD)).isEqualTo(0.5);
        }
    }
}
