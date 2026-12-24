package com.manhnv.capstonebakerai.recommendation.engine;

import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recommendation.engine.CommunityStats.Collaborative;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.*;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.*;

import static com.manhnv.capstonebakerai.recommendation.engine.RecommendationFixtures.*;
import static org.assertj.core.api.Assertions.*;

/**
 * Unit test cases for Scorer (features of a recipe for one customer, candidates, ranking and reasons).
 * Contexts are built by hand so every feature can be controlled.
 * Each nested class is one sheet in Report5_Unit Test; UTCID numbers restart in every sheet.
 */
public class ScorerTest {

    private final Scorer scorer = new Scorer();

    private static final UUID AN = id(1);
    private static final UUID FLOUR = id(100);
    private static final UUID MATCHA = id(101);
    private static final UUID GLUTEN = id(200);
    private static final UUID MILK = id(201);

    private static TasteProfile taste(Map<UUID, Double> ingredients, Map<UUID, Double> categories,
                                      Map<DifficultyEnum, Double> difficulties, Set<UUID> excluded, boolean hasHistory) {
        double norm = Math.sqrt(ingredients.values().stream().mapToDouble(v -> v > 0 ? v * v : 0).sum());
        double maxCategory = Math.max(0, categories.values().stream().mapToDouble(Double::doubleValue).max().orElse(0));
        double maxDifficulty = difficulties.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        return new TasteProfile(ingredients, norm, categories, maxCategory, difficulties, maxDifficulty, excluded, List.of(), hasHistory);
    }

    private static TasteProfile noTaste() {
        return taste(Map.of(), Map.of(), Map.of(), Set.of(), false);
    }

    // Snapshot with every ingredient rarity = 1, so cosine values are easy to check by hand.
    private static Snapshot flatSnapshot(List<RecipeItem> recipes, Map<UUID, String> hobbyNames) {
        Map<UUID, RecipeItem> byId = new LinkedHashMap<>();
        recipes.forEach(recipe -> byId.put(recipe.id(), recipe));
        Map<UUID, Double> rarity = new HashMap<>();
        recipes.forEach(recipe -> recipe.ingredients().keySet().forEach(i -> rarity.put(i, 1.0)));
        return new Snapshot(recipes, byId, List.of(), Map.of(), skillFit(), hobbyNames, rarity, NOW);
    }

    private static Scorer.Context context(Snapshot snapshot, CommunityStats stats, CustomerData customer,
                                          TasteProfile taste, Map<UUID, Double> collaborative, Map<UUID, UUID> source) {
        return new Scorer.Context(snapshot, stats, customer, taste, new Collaborative(collaborative, source), NOW);
    }

    private static CustomerData customer(SkillLevel skill, Set<UUID> hobbies) {
        return new CustomerData(AN, skill, hobbies, List.of());
    }

    /** Sheet "ScoreRecipeFeatures": features (content, skill, hobby, collaborative, quality). */
    @Nested
    class ScoreRecipeFeatures {

        private final RecipeItem matchaCake = recipe(id(10), CAKE, DifficultyEnum.EASY, Map.of(FLOUR, "Bột mì", MATCHA, "Bột matcha"));
        private final Snapshot snapshot = flatSnapshot(List.of(matchaCake), Map.of());
        private final CommunityStats stats = CommunityStats.compute(snapshot, NOW);

        // UTCID01
        @Test
        void content_shouldBeSixtyPercentIngredientCosinePlusFortyPercentCategory() {
            TasteProfile taste = taste(Map.of(MATCHA, 2.0, FLOUR, 1.0), Map.of(CAKE, 4.0), Map.of(), Set.of(), true);

            // cosine = 3 / (sqrt 2 x sqrt 5) = 0.9487; category 4 / 4 = 1
            assertThat(Scorer.content(matchaCake, taste, snapshot)).isCloseTo(0.969210, within(1e-6));
        }

        // UTCID02
        @Test
        void content_dislikedIngredientAndCategory_shouldNotGoNegative() {
            TasteProfile taste = taste(Map.of(MATCHA, -4.0, id(102), 2.0), Map.of(CAKE, -4.0, BREAD, 2.0), Map.of(), Set.of(), true);

            assertThat(Scorer.content(matchaCake, taste, snapshot)).isZero();
        }

        // UTCID03
        @Test
        void content_noTaste_shouldBeZero() {
            assertThat(Scorer.content(matchaCake, noTaste(), snapshot)).isZero();
        }

        // UTCID04
        @Test
        void content_recipeWithoutIngredients_shouldUseOnlyTheCategory() {
            RecipeItem plain = recipe(id(11), CAKE);
            TasteProfile taste = taste(Map.of(MATCHA, 2.0), Map.of(CAKE, 2.0, BREAD, 4.0), Map.of(), Set.of(), true);

            assertThat(Scorer.content(plain, taste, snapshot)).isCloseTo(0.4 * 0.5, within(1e-9));
        }

        // UTCID04b
        @Test
        void content_sharingARareIngredient_shouldBeatSharingACommonOne() {
            RecipeItem liked = recipe(id(20), CAKE, DifficultyEnum.EASY, Map.of(FLOUR, "Bột mì", MATCHA, "Bột matcha"));
            RecipeItem sharesFlour = recipe(id(21), BREAD, DifficultyEnum.EASY, Map.of(FLOUR, "Bột mì", id(102), "Men nở"));
            RecipeItem sharesMatcha = recipe(id(22), BREAD, DifficultyEnum.EASY, Map.of(MATCHA, "Bột matcha", id(103), "Kem"));
            RecipeItem plainBread = recipe(id(23), BREAD, DifficultyEnum.EASY, Map.of(FLOUR, "Bột mì"));
            Snapshot snap = snapshot(List.of(liked, sharesFlour, sharesMatcha, plainBread),
                    List.of(bookmark(AN, liked.id(), daysAgo(1))));
            TasteProfile taste = TasteProfile.build(snap.customer(AN), snap, NOW);

            assertThat(Scorer.content(sharesMatcha, taste, snap)).isGreaterThan(Scorer.content(sharesFlour, taste, snap));
        }

        // UTCID05
        @Test
        void skill_declaredLevel_shouldUseTheKnowledgeTable() {
            Scorer.Context beginner = context(snapshot, stats, customer(SkillLevel.BEGINNER, Set.of()), noTaste(), Map.of(), Map.of());

            assertThat(Scorer.skill(matchaCake, beginner)).isEqualTo(1.0);
            assertThat(Scorer.skill(recipe(id(12), BREAD, DifficultyEnum.HARD, Map.of()), beginner)).isEqualTo(0.2);
            assertThat(Scorer.skill(recipe(id(13), BREAD, null, Map.of()), beginner)).isEqualTo(0.5);
        }

        // UTCID06
        @Test
        void skill_noDeclaredLevel_shouldUseTheDifficultyTheCustomerLikes() {
            TasteProfile taste = taste(Map.of(), Map.of(), Map.of(DifficultyEnum.EASY, 4.0, DifficultyEnum.MEDIUM, 2.0), Set.of(), true);
            Scorer.Context context = context(snapshot, stats, customer(null, Set.of()), taste, Map.of(), Map.of());

            assertThat(Scorer.skill(recipe(id(12), CAKE, DifficultyEnum.MEDIUM, Map.of()), context)).isEqualTo(0.5);
            assertThat(Scorer.skill(recipe(id(13), CAKE, DifficultyEnum.HARD, Map.of()), context)).isZero();
        }

        // UTCID07
        @Test
        void skill_noLevelAndNoHistory_shouldBeZero() {
            Scorer.Context context = context(snapshot, stats, customer(null, Set.of()), noTaste(), Map.of(), Map.of());

            assertThat(Scorer.skill(matchaCake, context)).isZero();
        }

        // UTCID08
        @Test
        void features_shouldCombineAllFive() {
            TasteProfile taste = taste(Map.of(MATCHA, 2.0, FLOUR, 1.0), Map.of(CAKE, 4.0), Map.of(), Set.of(), true);
            Scorer.Context context = context(snapshot, stats, customer(SkillLevel.INTERMEDIATE, Set.of(id(500))), taste,
                    Map.of(matchaCake.id(), 0.8), Map.of());

            Features features = scorer.features(matchaCake, context);

            assertThat(features.content()).isCloseTo(0.969210, within(1e-6));
            assertThat(features.skill()).isEqualTo(0.7);
            assertThat(features.hobby()).isZero();               // nothing learned about the hobby yet
            assertThat(features.collaborative()).isEqualTo(0.8);
            assertThat(features.quality()).isEqualTo(0.4375);    // no ratings anywhere
        }

        // UTCID09
        @Test
        void hobby_shouldTakeTheStrongestOfTheCustomerHobbies() {
            // Hobby 500 holders like 5 cakes + 1 bread, others like breads (see CommunityStatsTest): cake score 0.1818.
            UUID hobby = id(500);
            UUID other = id(501);
            List<RecipeItem> recipes = new ArrayList<>();
            List<Signal> signals = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                UUID recipeId = id(1000 + i);
                recipes.add(recipe(recipeId, i < 6 ? CAKE : BREAD));
            }
            for (int i = 0; i < 5; i++) {
                signals.add(bookmark(id(2), id(1000 + i), daysAgo(3)));
            }
            signals.add(bookmark(id(2), id(1006), daysAgo(3)));
            signals.add(bookmark(id(3), id(1005), daysAgo(3)));
            for (int i = 7; i < 12; i++) {
                signals.add(bookmark(id(3), id(1000 + i), daysAgo(3)));
            }
            Snapshot snap = snapshot(recipes, signals, Map.of(), Map.of(id(2), Set.of(hobby)));
            CommunityStats community = CommunityStats.compute(snap, NOW);
            Scorer.Context context = context(snap, community, customer(null, Set.of(other, hobby)), noTaste(), Map.of(), Map.of());

            assertThat(Scorer.bestHobby(recipes.get(0), context)).contains(Map.entry(hobby, 0.1818));
            assertThat(Scorer.bestHobby(recipes.get(11), context)).isEmpty();
        }
    }

    /** Sheet "SelectCandidates": candidates. */
    @Nested
    class SelectCandidates {

        // UTCID01
        @Test
        void bookmarkedOrRatedRecipes_shouldBeLeftOut() {
            List<RecipeItem> recipes = List.of(recipe(id(10), CAKE), recipe(id(11), CAKE), recipe(id(12), BREAD));
            Snapshot snapshot = flatSnapshot(recipes, Map.of());
            TasteProfile taste = taste(Map.of(), Map.of(), Map.of(), Set.of(id(11)), true);

            List<RecipeItem> candidates = scorer.candidates(context(snapshot, CommunityStats.compute(snapshot, NOW),
                    customer(null, Set.of()), taste, Map.of(), Map.of()));

            assertThat(candidates).extracting(RecipeItem::id).containsExactly(id(10), id(12));
        }

        // UTCID02
        @Test
        void recipesCreatedAtOrAfterNow_shouldBeLeftOut() {
            List<RecipeItem> recipes = List.of(
                    new RecipeItem(id(10), "Cũ", CAKE, "Bánh bông lan", DifficultyEnum.EASY, daysAgo(1), Map.of()),
                    new RecipeItem(id(11), "Vừa tạo", CAKE, "Bánh bông lan", DifficultyEnum.EASY, NOW, Map.of()),
                    new RecipeItem(id(12), "Tương lai", CAKE, "Bánh bông lan", DifficultyEnum.EASY, NOW.plusSeconds(60), Map.of()),
                    new RecipeItem(id(13), "Không ngày", CAKE, "Bánh bông lan", DifficultyEnum.EASY, null, Map.of()));
            Snapshot snapshot = flatSnapshot(recipes, Map.of());

            List<RecipeItem> candidates = scorer.candidates(context(snapshot, CommunityStats.compute(snapshot, NOW),
                    customer(null, Set.of()), noTaste(), Map.of(), Map.of()));

            assertThat(candidates).extracting(RecipeItem::id).containsExactly(id(10), id(13));
        }

        // UTCID03
        @Test
        void nothingPublished_shouldGiveNoCandidates() {
            Snapshot snapshot = flatSnapshot(List.of(), Map.of());

            assertThat(scorer.candidates(context(snapshot, CommunityStats.compute(snapshot, NOW),
                    customer(null, Set.of()), noTaste(), Map.of(), Map.of()))).isEmpty();
        }

        private List<RecipeItem> candidatesFor(Set<UUID> customerAllergens, List<RecipeItem> recipes) {
            Snapshot snapshot = flatSnapshot(recipes, Map.of());
            CustomerData customer = new CustomerData(AN, null, Set.of(), List.of(), customerAllergens);
            return scorer.candidates(context(snapshot, CommunityStats.compute(snapshot, NOW), customer, noTaste(),
                    Map.of(), Map.of()));
        }

        private RecipeItem withAllergens(UUID id, Set<UUID> allergens) {
            return new RecipeItem(id, "Món " + id.getLeastSignificantBits(), CAKE, "Bánh bông lan",
                    DifficultyEnum.EASY, LONG_AGO, Map.of(), allergens);
        }

        // UTCID04
        @Test
        void recipesWithTheCustomerAllergens_shouldBeLeftOut() {
            List<RecipeItem> candidates = candidatesFor(Set.of(MILK), List.of(
                    withAllergens(id(10), Set.of(GLUTEN, MILK)),
                    withAllergens(id(11), Set.of(GLUTEN)),
                    withAllergens(id(12), Set.of(MILK)),
                    withAllergens(id(13), Set.of())));

            assertThat(candidates).extracting(RecipeItem::id).containsExactly(id(11), id(13));
        }

        // UTCID05
        @Test
        void customerWithoutAllergens_shouldKeepEveryRecipe() {
            List<RecipeItem> candidates = candidatesFor(Set.of(), List.of(
                    withAllergens(id(10), Set.of(GLUTEN, MILK)),
                    withAllergens(id(11), Set.of())));

            assertThat(candidates).extracting(RecipeItem::id).containsExactly(id(10), id(11));
        }

        // UTCID06
        @Test
        void severalCustomerAllergens_shouldLeaveOutRecipesWithAnyOfThem() {
            List<RecipeItem> candidates = candidatesFor(Set.of(MILK, GLUTEN), List.of(
                    withAllergens(id(10), Set.of(GLUTEN)),
                    withAllergens(id(11), Set.of(MILK)),
                    withAllergens(id(12), Set.of(id(202)))));

            assertThat(candidates).extracting(RecipeItem::id).containsExactly(id(12));
        }

        private RecipeItem withDiet(UUID id, Set<UUID> allergens, boolean vegetarian) {
            return new RecipeItem(id, "Món " + id.getLeastSignificantBits(), CAKE, "Bánh bông lan",
                    DifficultyEnum.EASY, LONG_AGO, Map.of(), allergens, vegetarian);
        }

        // UTCID07
        @Test
        void vegetarianCustomer_shouldKeepOnlyVegetarianRecipesWithoutTheirAllergens() {
            Snapshot snapshot = flatSnapshot(List.of(
                    withDiet(id(10), Set.of(), true),
                    withDiet(id(11), Set.of(), false),
                    withDiet(id(12), Set.of(MILK), true),
                    withDiet(id(13), Set.of(GLUTEN), true)), Map.of());
            CustomerData vegetarian = new CustomerData(AN, null, Set.of(), List.of(), Set.of(MILK), true);

            List<RecipeItem> candidates = scorer.candidates(context(snapshot, CommunityStats.compute(snapshot, NOW),
                    vegetarian, noTaste(), Map.of(), Map.of()));

            // id(11) is not vegetarian (or not tagged yet); id(12) has the customer's allergen.
            assertThat(candidates).extracting(RecipeItem::id).containsExactly(id(10), id(13));
        }

        // UTCID08
        @Test
        void vegetarianCustomerAndNoVegetarianRecipe_shouldGiveNoCandidatesRatherThanOthers() {
            Snapshot snapshot = flatSnapshot(List.of(
                    withDiet(id(10), Set.of(), false),
                    withDiet(id(11), Set.of(), false)), Map.of());
            CustomerData vegetarian = new CustomerData(AN, null, Set.of(), List.of(), Set.of(), true);

            assertThat(scorer.candidates(context(snapshot, CommunityStats.compute(snapshot, NOW),
                    vegetarian, noTaste(), Map.of(), Map.of()))).isEmpty();
        }
    }

    /** Sheet "RankRecommendations": rank. */
    @Nested
    class RankRecommendations {

        // Collaborative-only weights: the score of a recipe is exactly the collaborative value given below.
        private final Weights collaborativeOnly = new Weights(0, 0, 0, 1, 0);
        private final TasteProfile withHistory = taste(Map.of(), Map.of(), Map.of(), Set.of(), true);

        private List<ScoredRecipe> rank(List<RecipeItem> recipes, Map<UUID, Double> scores, TasteProfile taste,
                                        SkillLevel skill, Weights weights, int limit, boolean withReasons) {
            Snapshot snapshot = flatSnapshot(recipes, Map.of());
            return scorer.rank(context(snapshot, CommunityStats.compute(snapshot, NOW), customer(skill, Set.of()),
                    taste, scores, Map.of()), weights, limit, withReasons);
        }

        // UTCID01
        @Test
        void shouldSortByScoreAndKeepTheLimit() {
            List<RecipeItem> recipes = List.of(recipe(id(10), CAKE), recipe(id(11), BREAD), recipe(id(12), COOKIE));

            List<ScoredRecipe> result = rank(recipes, Map.of(id(10), 0.2, id(11), 0.9, id(12), 0.5),
                    withHistory, null, collaborativeOnly, 2, false);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(11), id(12));
            assertThat(result.get(0).score()).isEqualTo(0.9);
            assertThat(result.get(0).reasons()).isEmpty();
        }

        // UTCID02
        @Test
        void equalScores_shouldBeOrderedByRecipeId() {
            List<RecipeItem> recipes = List.of(recipe(id(12), CAKE), recipe(id(10), BREAD), recipe(id(11), COOKIE));

            List<ScoredRecipe> result = rank(recipes, Map.of(), withHistory, null, collaborativeOnly, 3, false);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(10), id(11), id(12));
        }

        // UTCID03
        @Test
        void moreThanThreeOfOneCategory_shouldMakeRoomForOtherCategories() {
            List<RecipeItem> recipes = new ArrayList<>();
            Map<UUID, Double> scores = new HashMap<>();
            for (int i = 0; i < 5; i++) {
                recipes.add(recipe(id(10 + i), CAKE));
                scores.put(id(10 + i), 0.9 - i * 0.01);
            }
            recipes.add(recipe(id(20), BREAD));
            scores.put(id(20), 0.3);
            recipes.add(recipe(id(21), BREAD));
            scores.put(id(21), 0.2);

            List<ScoredRecipe> result = rank(recipes, scores, withHistory, null, collaborativeOnly, 5, false);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(10), id(11), id(12), id(20), id(21));
        }

        // UTCID04
        @Test
        void notEnoughOtherCategories_shouldFillWithTheBestSkipped() {
            List<RecipeItem> recipes = new ArrayList<>();
            Map<UUID, Double> scores = new HashMap<>();
            for (int i = 0; i < 5; i++) {
                recipes.add(recipe(id(10 + i), CAKE));
                scores.put(id(10 + i), 0.9 - i * 0.01);
            }
            recipes.add(recipe(id(20), BREAD));
            scores.put(id(20), 0.3);

            List<ScoredRecipe> result = rank(recipes, scores, withHistory, null, collaborativeOnly, 5, false);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(10), id(11), id(12), id(20), id(13));
        }

        // UTCID05
        @Test
        void recipesWithoutCategory_shouldShareTheLimitOfThree() {
            List<RecipeItem> recipes = new ArrayList<>();
            Map<UUID, Double> scores = new HashMap<>();
            for (int i = 0; i < 4; i++) {
                recipes.add(recipe(id(10 + i), null));
                scores.put(id(10 + i), 0.9 - i * 0.01);
            }
            recipes.add(recipe(id(20), BREAD));
            scores.put(id(20), 0.1);

            List<ScoredRecipe> result = rank(recipes, scores, withHistory, null, collaborativeOnly, 4, false);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(10), id(11), id(12), id(20));
        }

        // UTCID06
        @Test
        void newCustomer_shouldUseWeightsWithoutContentAndCollaborative() {
            // Collaborative favours the hard recipe, but a new beginner has no history: the skill share decides.
            List<RecipeItem> recipes = List.of(
                    recipe(id(10), CAKE, DifficultyEnum.HARD, Map.of()),
                    recipe(id(11), BREAD, DifficultyEnum.EASY, Map.of()));

            List<ScoredRecipe> result = rank(recipes, Map.of(id(10), 1.0), noTaste(), SkillLevel.BEGINNER,
                    new Weights(0, 0.5, 0, 0.5, 0), 2, false);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(11), id(10));
            assertThat(result.get(0).score()).isEqualTo(1.0);     // skill weight became 1
            assertThat(result.get(1).score()).isEqualTo(0.2);
        }

        // UTCID07
        @Test
        void withReasons_shouldRoundScoreAndExplain() {
            List<RecipeItem> recipes = List.of(recipe(id(10), CAKE));

            List<ScoredRecipe> result = rank(recipes, Map.of(id(10), 0.123456789), withHistory, null, collaborativeOnly, 20, true);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).score()).isEqualTo(0.1235);
            assertThat(result.get(0).reasons()).containsExactly("Người có gu giống bạn cũng thích");
        }

        // UTCID09
        @Test
        void bestScoredRecipeWithTheCustomerAllergen_shouldNeverBeShown() {
            List<RecipeItem> recipes = List.of(
                    new RecipeItem(id(10), "Bánh bơ", CAKE, "Bánh bông lan", DifficultyEnum.EASY, LONG_AGO, Map.of(), Set.of(MILK)),
                    recipe(id(11), BREAD), recipe(id(12), COOKIE));
            Snapshot snapshot = flatSnapshot(recipes, Map.of());
            CustomerData allergic = new CustomerData(AN, null, Set.of(), List.of(), Set.of(MILK));

            List<ScoredRecipe> result = scorer.rank(context(snapshot, CommunityStats.compute(snapshot, NOW), allergic,
                    withHistory, Map.of(id(10), 0.9, id(11), 0.5, id(12), 0.2), Map.of()), collaborativeOnly, 3, true);

            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(11), id(12));
        }

        // UTCID08
        @Test
        void noCandidates_shouldGiveAnEmptyList() {
            assertThat(rank(List.of(), Map.of(), withHistory, null, collaborativeOnly, 20, true)).isEmpty();
        }

        // UTCID10
        @Test
        void vegetarianCustomer_shouldRankOnlyVegetarianRecipesEvenWhenOthersScoreHigher() {
            List<RecipeItem> recipes = List.of(
                    new RecipeItem(id(10), "Bánh flan", CAKE, "Bánh bông lan", DifficultyEnum.EASY, LONG_AGO, Map.of(), Set.of(), true),
                    new RecipeItem(id(11), "Panna cotta", CAKE, "Bánh bông lan", DifficultyEnum.EASY, LONG_AGO, Map.of(), Set.of(), false),
                    new RecipeItem(id(12), "Bánh quy sữa", COOKIE, "Bánh quy", DifficultyEnum.EASY, LONG_AGO, Map.of(), Set.of(), true));
            Snapshot snapshot = flatSnapshot(recipes, Map.of());
            CustomerData vegetarian = new CustomerData(AN, null, Set.of(), List.of(), Set.of(), true);

            List<ScoredRecipe> result = scorer.rank(context(snapshot, CommunityStats.compute(snapshot, NOW), vegetarian,
                    withHistory, Map.of(id(10), 0.3, id(11), 0.9, id(12), 0.5), Map.of()), collaborativeOnly, 10, false);

            // Panna cotta scores best but is not vegetarian: the list is shorter rather than including it.
            assertThat(result).extracting(ScoredRecipe::recipeId).containsExactly(id(12), id(10));
        }
    }

    /** Sheet "ExplainRecommendation": reasons. */
    @Nested
    class ExplainRecommendation {

        private final RecipeItem matchaCake = new RecipeItem(id(10), "Bánh matcha", CAKE, "Bánh bông lan",
                DifficultyEnum.EASY, LONG_AGO, Map.of(FLOUR, "Bột Mì", MATCHA, "Bột Matcha"));
        private final RecipeItem source = new RecipeItem(id(11), "Bánh bông lan trứng muối", CAKE, "Bánh bông lan",
                DifficultyEnum.EASY, LONG_AGO, Map.of());

        private List<String> reasons(Features features, Weights weights, CustomerData customer, TasteProfile taste,
                                     Map<UUID, UUID> collaborativeSource, List<Signal> signals) {
            List<RecipeItem> recipes = List.of(matchaCake, source);
            Snapshot snapshot = flatSnapshot(recipes, Map.of(id(500), "Làm bánh Nhật"));
            CommunityStats stats = CommunityStats.compute(snapshot(recipes, signals), NOW);
            return Scorer.reasons(matchaCake, features, weights,
                    context(snapshot, stats, customer, taste, Map.of(), collaborativeSource));
        }

        // UTCID01
        @Test
        void content_shouldNameTheCustomerFavouriteIngredients() {
            TasteProfile taste = taste(Map.of(MATCHA, 3.0, FLOUR, 1.0), Map.of(), Map.of(), Set.of(), true);

            assertThat(reasons(new Features(1, 0, 0, 0, 0), new Weights(1, 0, 0, 0, 0), customer(null, Set.of()), taste, Map.of(), List.of()))
                    .containsExactly("Có nguyên liệu bạn hay dùng: bột matcha, bột mì");
        }

        // UTCID02
        @Test
        void content_noSharedIngredient_shouldNameTheCategory() {
            TasteProfile taste = taste(Map.of(), Map.of(CAKE, 2.0), Map.of(), Set.of(), true);

            assertThat(reasons(new Features(0.4, 0, 0, 0, 0), new Weights(1, 0, 0, 0, 0), customer(null, Set.of()), taste, Map.of(), List.of()))
                    .containsExactly("Thuộc loại bánh bạn hay xem: Bánh bông lan");
        }

        // UTCID03
        @Test
        void skill_shouldNameTheDeclaredLevel() {
            Features features = new Features(0, 1, 0, 0, 0);
            Weights weights = new Weights(0, 1, 0, 0, 0);

            assertThat(reasons(features, weights, customer(SkillLevel.BEGINNER, Set.of()), noTaste(), Map.of(), List.of()))
                    .containsExactly("Phù hợp trình độ người mới");
            assertThat(reasons(features, weights, customer(SkillLevel.INTERMEDIATE, Set.of()), noTaste(), Map.of(), List.of()))
                    .containsExactly("Phù hợp trình độ trung cấp");
            assertThat(reasons(features, weights, customer(SkillLevel.ADVANCED, Set.of()), noTaste(), Map.of(), List.of()))
                    .containsExactly("Phù hợp trình độ nâng cao");
            assertThat(reasons(features, weights, customer(null, Set.of()), noTaste(), Map.of(), List.of()))
                    .containsExactly("Độ khó giống các món bạn hay chọn");
        }

        // UTCID04
        @Test
        void collaborative_shouldNameTheLikedRecipe() {
            assertThat(reasons(new Features(0, 0, 0, 1, 0), new Weights(0, 0, 0, 1, 0), customer(null, Set.of()), noTaste(),
                    Map.of(matchaCake.id(), source.id()), List.of()))
                    .containsExactly("Người thích \"Bánh bông lan trứng muối\" cũng thích món này");
        }

        // UTCID05
        @Test
        void collaborative_unknownSource_shouldUseTheGenericSentence() {
            assertThat(reasons(new Features(0, 0, 0, 1, 0), new Weights(0, 0, 0, 1, 0), customer(null, Set.of()), noTaste(),
                    Map.of(), List.of()))
                    .containsExactly("Người có gu giống bạn cũng thích");
        }

        // UTCID06
        @Test
        void quality_highlyRated_shouldShowStarsAndCount() {
            assertThat(reasons(new Features(0, 0, 0, 0, 0.9), Weights.qualityOnly(), customer(null, Set.of()), noTaste(), Map.of(),
                    List.of(rating(id(2), matchaCake.id(), 4, daysAgo(1)), rating(id(3), matchaCake.id(), 5, daysAgo(1)))))
                    .containsExactly("Được đánh giá cao (4,5★, 2 lượt)");
        }

        // UTCID07
        @Test
        void quality_onlyPopular_shouldSayManyPeopleAreInterested() {
            assertThat(reasons(new Features(0, 0, 0, 0, 0.5), Weights.qualityOnly(), customer(null, Set.of()), noTaste(), Map.of(),
                    List.of(view(id(2), matchaCake.id(), daysAgo(1)))))
                    .containsExactly("Đang được nhiều người quan tâm");
        }

        // UTCID08
        @Test
        void hobby_shouldNameTheHobby() {
            // Learned link: the hobby 500 holder likes 5 cakes; everybody else likes 5 cakes and 20 breads
            // -> cake share 1/3 overall, 100% for the hobby -> score 0.5.
            List<Signal> signals = new ArrayList<>(List.of(bookmark(id(2), matchaCake.id(), daysAgo(1))));
            for (int i = 0; i < 5; i++) {
                signals.add(bookmark(id(3 + i), source.id(), daysAgo(1)));
            }
            List<RecipeItem> recipes = new ArrayList<>(List.of(matchaCake, source));
            for (int i = 0; i < 20; i++) {
                recipes.add(recipe(id(2000 + i), BREAD));
                signals.add(bookmark(id(50), id(2000 + i), daysAgo(1)));
            }
            for (int i = 0; i < 4; i++) {
                recipes.add(recipe(id(3000 + i), CAKE));
                signals.add(bookmark(id(2), id(3000 + i), daysAgo(1)));
            }
            Snapshot snap = snapshot(recipes, signals, Map.of(), Map.of(id(2), Set.of(id(500))));
            Snapshot named = new Snapshot(snap.recipes(), snap.recipesById(), snap.signals(), snap.customers(), snap.skillFit(),
                    Map.of(id(500), "Làm bánh Nhật"), snap.ingredientRarity(), NOW);
            Scorer.Context context = context(named, CommunityStats.compute(snap, NOW), customer(null, Set.of(id(500))),
                    noTaste(), Map.of(), Map.of());

            assertThat(Scorer.reasons(matchaCake, new Features(0, 0, 1, 0, 0), new Weights(0, 0, 1, 0, 0), context))
                    .containsExactly("Hợp với sở thích Làm bánh Nhật");
        }

        // UTCID09
        @Test
        void shouldGiveAtMostTwoReasonsStrongestFirst() {
            TasteProfile taste = taste(Map.of(MATCHA, 3.0), Map.of(), Map.of(), Set.of(), true);

            assertThat(reasons(new Features(0.5, 1, 0, 0.9, 0), new Weights(0.2, 0.3, 0, 0.5, 0),
                    customer(SkillLevel.BEGINNER, Set.of()), taste, Map.of(), List.of()))
                    .containsExactly("Người có gu giống bạn cũng thích", "Phù hợp trình độ người mới");
        }

        // UTCID10
        @Test
        void contributionsBelowThreshold_shouldUseTheDefaultSentence() {
            // 0.1 x 0.29 = 0.029 < 0.03
            assertThat(reasons(new Features(0, 0.29, 0, 0, 0), new Weights(0, 0.1, 0, 0, 0.9),
                    customer(SkillLevel.BEGINNER, Set.of()), noTaste(), Map.of(), List.of()))
                    .containsExactly("Gợi ý nổi bật dành cho bạn");
        }
    }
}
