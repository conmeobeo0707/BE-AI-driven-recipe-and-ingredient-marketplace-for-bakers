package com.manhnv.capstonebakerai.recommendation.engine;

import com.manhnv.capstonebakerai.recommendation.engine.CommunityStats.Collaborative;
import com.manhnv.capstonebakerai.recommendation.engine.CommunityStats.HobbyCategory;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.RecipeItem;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.Signal;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.manhnv.capstonebakerai.recommendation.engine.RecommendationFixtures.*;
import static org.assertj.core.api.Assertions.*;

/**
 * Unit test cases for CommunityStats (what everybody likes, counted strictly before a cutoff).
 * Each nested class is one sheet in Report5_Unit Test; UTCID numbers restart in every sheet.
 */
public class CommunityStatsTest {

    private static CommunityStats stats(List<RecipeItem> recipes, List<Signal> signals) {
        return CommunityStats.compute(snapshot(recipes, signals), NOW);
    }

    /** Sheet "ComputeRecipeQuality": quality, popularity, ratingAverage, ratingCount. */
    @Nested
    class ComputeRecipeQuality {

        private final UUID a = id(10);
        private final UUID b = id(11);
        private final UUID c = id(12);
        private final List<RecipeItem> recipes = List.of(recipe(a, CAKE), recipe(b, CAKE), recipe(c, BREAD));

        // UTCID01
        @Test
        void noRatingsAnywhere_shouldUseDefaultMeanAndNoPopularity() {
            CommunityStats stats = stats(recipes, List.of());

            assertThat(stats.quality(a)).isCloseTo(0.7 * (3.5 - 1) / 4, within(1e-9));   // 0.4375
            assertThat(stats.popularity(a)).isZero();
            assertThat(stats.ratingCount(a)).isZero();
            assertThat(stats.ratingAverage(a)).isZero();
        }

        // UTCID02
        @Test
        void ratedRecipes_shouldBlendBayesianRatingAndPopularity() {
            CommunityStats stats = stats(recipes, List.of(
                    rating(id(1), a, 5, daysAgo(2)),
                    rating(id(2), a, 5, daysAgo(2)),
                    rating(id(3), b, 3, daysAgo(2))));

            assertThat(stats.ratingCount(a)).isEqualTo(2);
            assertThat(stats.ratingAverage(a)).isEqualTo(5.0);
            assertThat(stats.popularity(a)).isEqualTo(1.0);                                  // 6 points, the most
            assertThat(stats.popularity(b)).isCloseTo(Math.log(4) / Math.log(7), within(1e-9));
            assertThat(stats.quality(a)).isCloseTo(0.916667, within(1e-6));
            assertThat(stats.quality(b)).isCloseTo(0.758169, within(1e-6));
        }

        // UTCID03
        @Test
        void singleFiveStar_shouldNotBeatManyHighRatings() {
            List<Signal> signals = new ArrayList<>(List.of(rating(id(1), a, 5, daysAgo(2))));
            for (int i = 0; i < 20; i++) {
                signals.add(rating(id(100 + i), b, i % 2 == 0 ? 4 : 5, daysAgo(2)));
            }

            CommunityStats stats = stats(recipes, signals);

            assertThat(stats.ratingAverage(b)).isEqualTo(4.5);
            assertThat(stats.quality(b)).isGreaterThan(stats.quality(a));
        }

        // UTCID04
        @Test
        void repeatedViews_shouldCountOncePerCustomer() {
            List<Signal> signals = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                signals.add(view(id(1), a, daysAgo(1)));
            }
            signals.add(bookmark(id(2), b, daysAgo(1)));

            CommunityStats stats = stats(recipes, signals);

            assertThat(stats.popularity(a)).isCloseTo(Math.log(2) / Math.log(4), within(1e-9));   // 1 vs 3 points
            assertThat(stats.popularity(b)).isEqualTo(1.0);
        }

        // UTCID05
        @Test
        void ratingOlderThan30Days_shouldCountForRatingButNotPopularity() {
            CommunityStats stats = stats(recipes, List.of(rating(id(1), a, 4, daysAgo(40))));

            assertThat(stats.ratingCount(a)).isEqualTo(1);
            assertThat(stats.popularity(a)).isZero();
        }

        // UTCID06
        @Test
        void signalAtOrAfterTheCutoff_shouldBeIgnored() {
            CommunityStats stats = stats(recipes, List.of(rating(id(1), a, 5, NOW), bookmark(id(2), b, NOW.plusSeconds(60))));

            assertThat(stats.ratingCount(a)).isZero();
            assertThat(stats.popularity(b)).isZero();
        }
    }

    /** Sheet "CollaborativeFiltering": collaborative. */
    @Nested
    class CollaborativeFiltering {

        private final UUID me = id(1);
        private final UUID u1 = id(2);
        private final UUID u2 = id(3);
        private final UUID u3 = id(4);
        private final UUID a = id(10);
        private final UUID b = id(11);
        private final UUID d = id(12);
        private final UUID x = id(13);
        private final List<RecipeItem> recipes = List.of(recipe(a, CAKE), recipe(b, CAKE), recipe(d, BREAD), recipe(x, BREAD));

        // UTCID01
        @Test
        void sharedLikers_shouldGiveCosineSimilarityAndSource() {
            CommunityStats stats = stats(recipes, List.of(
                    bookmark(me, a, daysAgo(5)),
                    bookmark(u1, a, daysAgo(5)), bookmark(u1, b, daysAgo(5)),
                    bookmark(u2, a, daysAgo(5)), bookmark(u2, b, daysAgo(5)), bookmark(u2, d, daysAgo(5)),
                    bookmark(u3, d, daysAgo(5))));

            Collaborative result = stats.collaborative(me, List.of(a));

            assertThat(result.scores()).containsOnlyKeys(b, d);
            assertThat(result.scores().get(b)).isCloseTo(1.0, within(1e-9));   // 2 / sqrt(2 x 2)
            assertThat(result.scores().get(d)).isCloseTo(0.5, within(1e-9));   // 1 / sqrt(2 x 2)
            assertThat(result.source()).containsEntry(b, a).containsEntry(d, a);
        }

        // UTCID02
        @Test
        void severalLikedRecipes_shouldAddUpAndScaleByTheBest() {
            CommunityStats stats = stats(recipes, List.of(
                    bookmark(me, a, daysAgo(5)), bookmark(me, x, daysAgo(5)),
                    bookmark(u1, a, daysAgo(5)), bookmark(u1, x, daysAgo(5)), bookmark(u1, b, daysAgo(5))));

            Collaborative result = stats.collaborative(me, List.of(a, x));

            assertThat(result.scores().get(b)).isCloseTo(1.0, within(1e-9));   // 1 + 1, scaled by 2
            assertThat(result.scores().get(x)).isCloseTo(0.5, within(1e-9));
            assertThat(result.scores().get(a)).isCloseTo(0.5, within(1e-9));
            assertThat(result.source()).containsEntry(b, a);                   // first strongest link wins
        }

        // UTCID03
        @Test
        void weakEvidence_shouldStillBeScaledToTheStrongestLink() {
            CommunityStats stats = stats(recipes, List.of(
                    bookmark(me, a, daysAgo(5)),
                    bookmark(u1, a, daysAgo(5)), bookmark(u1, b, daysAgo(5)),
                    bookmark(u2, b, daysAgo(5)), bookmark(u3, b, daysAgo(5))));

            Collaborative result = stats.collaborative(me, List.of(a));

            // raw similarity is 1 / sqrt(3), but scores are always divided by the strongest one
            assertThat(result.scores().get(b)).isCloseTo(1.0, within(1e-9));
        }

        // UTCID04
        @Test
        void customerIsTheOnlyLiker_shouldGiveNothing() {
            CommunityStats stats = stats(recipes, List.of(bookmark(me, a, daysAgo(5)), bookmark(me, b, daysAgo(5))));

            assertThat(stats.collaborative(me, List.of(a)).scores()).isEmpty();
        }

        // UTCID05
        @Test
        void ownLikes_shouldNotLinkRecipesForTheCustomer() {
            CommunityStats stats = stats(recipes, List.of(
                    bookmark(me, a, daysAgo(5)), bookmark(me, b, daysAgo(5)),
                    bookmark(u1, a, daysAgo(5))));

            assertThat(stats.collaborative(me, List.of(a)).scores()).isEmpty();
        }

        // UTCID06
        @Test
        void noLikedRecipes_shouldGiveNothing() {
            CommunityStats stats = stats(recipes, List.of(bookmark(u1, a, daysAgo(5)), bookmark(u1, b, daysAgo(5))));

            Collaborative result = stats.collaborative(me, List.of());

            assertThat(result.scores()).isEmpty();
            assertThat(result.source()).isEmpty();
        }

        // UTCID07
        @Test
        void likesAfterTheCutoff_shouldNotBeUsed() {
            CommunityStats stats = stats(recipes, List.of(
                    bookmark(me, a, daysAgo(5)),
                    bookmark(u1, a, daysAgo(5)), bookmark(u1, b, NOW.plusSeconds(3600))));

            assertThat(stats.collaborative(me, List.of(a)).scores()).isEmpty();
        }

        // UTCID08
        @Test
        void viewsAndLowRatings_shouldNotCountAsLikes() {
            CommunityStats stats = stats(recipes, List.of(
                    bookmark(me, a, daysAgo(5)),
                    bookmark(u1, a, daysAgo(5)), view(u1, b, daysAgo(5)), rating(u1, d, 3, daysAgo(5))));

            assertThat(stats.collaborative(me, List.of(a)).scores()).isEmpty();
        }
    }

    /** Sheet "LearnHobbyCategory": hobbyCategory, hobbyScore, learnedHobbyCategories, hobbyLikes. */
    @Nested
    class LearnHobbyCategory {

        // Hobby H (held by h1, h2) likes 5 cakes and 1 bread; o1 and o2 (no hobby H) like 1 cake and 5 breads.
        // Total 12 likes: 6 cake, 6 bread -> average share of cake = 0.5.
        private final UUID hobby = id(500);
        private final UUID smallHobby = id(501);
        private final UUID h1 = id(1);
        private final UUID h2 = id(2);
        private final UUID o1 = id(3);
        private final UUID o2 = id(4);
        private final UUID k1 = id(10), k2 = id(11), k3 = id(12), k4 = id(13);
        private final UUID b1 = id(20), b2 = id(21), b3 = id(22);
        private final List<RecipeItem> recipes = List.of(recipe(k1, CAKE), recipe(k2, CAKE), recipe(k3, CAKE), recipe(k4, CAKE),
                recipe(b1, BREAD), recipe(b2, BREAD), recipe(b3, BREAD), recipe(id(30), COOKIE));
        private final List<Signal> signals = List.of(
                bookmark(h1, k1, daysAgo(5)), bookmark(h1, k2, daysAgo(5)), bookmark(h1, k3, daysAgo(5)),
                bookmark(h2, k1, daysAgo(5)), bookmark(h2, k2, daysAgo(5)), bookmark(h2, b1, daysAgo(5)),
                bookmark(o1, k4, daysAgo(5)), bookmark(o1, b1, daysAgo(5)), bookmark(o1, b2, daysAgo(5)), bookmark(o1, b3, daysAgo(5)),
                bookmark(o2, b2, daysAgo(5)), bookmark(o2, b3, daysAgo(5)));
        private final Map<UUID, Set<UUID>> hobbies = Map.of(h1, Set.of(hobby), h2, Set.of(hobby), o2, Set.of(smallHobby));

        private CommunityStats stats(List<Signal> signals) {
            return CommunityStats.compute(snapshot(recipes, signals, Map.of(), hobbies), NOW);
        }

        // UTCID01
        @Test
        void categoryLikedMoreThanAverage_shouldGetLiftAndScore() {
            HobbyCategory link = stats(signals).hobbyCategory(null, hobby, CAKE);

            assertThat(link.likesInCategory()).isEqualTo(5);
            assertThat(link.likes()).isEqualTo(6);
            assertThat(link.share()).isEqualTo(0.6818);     // (5 + 5 x 0.5) / (6 + 5)
            assertThat(link.lift()).isEqualTo(1.3636);
            assertThat(link.score()).isEqualTo(0.1818);     // (1.3636 - 1) / 2
        }

        // UTCID02
        @Test
        void categoryLikedLessThanAverage_shouldScoreZero() {
            HobbyCategory link = stats(signals).hobbyCategory(null, hobby, BREAD);

            assertThat(link.lift()).isLessThan(1);
            assertThat(link.score()).isZero();
        }

        // UTCID03
        @Test
        void customerOwnLikes_shouldBeLeftOut() {
            CommunityStats stats = stats(signals);

            // Without h1 only h2's 3 likes remain: fewer than 5, nothing learned.
            assertThat(stats.hobbyCategory(h1, hobby, CAKE)).isNull();
            assertThat(stats.hobbyScore(h1, hobby, CAKE)).isZero();
        }

        // UTCID04
        @Test
        void customerNotHoldingTheHobby_shouldNotChangeTheCounts() {
            assertThat(stats(signals).hobbyCategory(o1, hobby, CAKE).score()).isEqualTo(0.1818);
        }

        // UTCID05
        @Test
        void hobbyWithFewerThanFiveLikes_shouldNotBeLearned() {
            assertThat(stats(signals).hobbyCategory(null, smallHobby, BREAD)).isNull();
        }

        // UTCID06
        @Test
        void noCategoryOrNoLikes_shouldReturnNull() {
            assertThat(stats(signals).hobbyCategory(null, hobby, null)).isNull();
            assertThat(stats(List.of()).hobbyCategory(null, hobby, CAKE)).isNull();
        }

        // UTCID07
        @Test
        void categoryNobodyLiked_shouldReturnNull() {
            assertThat(stats(signals).hobbyCategory(null, hobby, COOKIE)).isNull();
        }

        // UTCID08
        @Test
        void bookmarkAndFiveStarOfSameRecipe_shouldCountAsOneLike() {
            List<Signal> withRating = new ArrayList<>(signals);
            withRating.add(rating(h1, k1, 5, daysAgo(4)));

            CommunityStats stats = stats(withRating);

            assertThat(stats.hobbyLikes(hobby)).isEqualTo(6);
            assertThat(stats.hobbyCategory(null, hobby, CAKE).score()).isEqualTo(0.1818);
        }

        // UTCID09
        @Test
        void allLikesInARareCategory_shouldBeCappedAtScoreOne() {
            // hobby likes 10 cakes; others like 30 breads -> cake share 0.25, hobby share 0.75, lift exactly 3.
            List<RecipeItem> many = new ArrayList<>();
            List<Signal> likes = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                UUID recipeId = id(1000 + i);
                many.add(recipe(recipeId, i < 10 ? CAKE : BREAD));
                likes.add(bookmark(i < 10 ? h1 : o1, recipeId, daysAgo(5)));
            }
            CommunityStats stats = CommunityStats.compute(snapshot(many, likes, Map.of(), hobbies), NOW);

            HobbyCategory link = stats.hobbyCategory(null, hobby, CAKE);
            assertThat(link.lift()).isEqualTo(3.0);
            assertThat(link.score()).isEqualTo(1.0);
        }

        // UTCID10
        @Test
        void learnedHobbyCategories_shouldListOnlyPositiveLinks() {
            CommunityStats stats = stats(signals);

            Map<UUID, List<HobbyCategory>> learned = stats.learnedHobbyCategories();

            assertThat(learned).containsOnlyKeys(hobby);
            assertThat(learned.get(hobby)).extracting(HobbyCategory::categoryId).containsExactly(CAKE);
            assertThat(stats.hobbyLikes(hobby)).isEqualTo(6);
            assertThat(stats.hobbyLikes(id(999))).isZero();
        }
    }
}
