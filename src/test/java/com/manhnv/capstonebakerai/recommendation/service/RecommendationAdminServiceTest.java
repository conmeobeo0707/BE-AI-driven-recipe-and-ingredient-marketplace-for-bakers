package com.manhnv.capstonebakerai.recommendation.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recommendation.config.RecommendationProperties;
import com.manhnv.capstonebakerai.recommendation.dto.KnowledgeResponse;
import com.manhnv.capstonebakerai.recommendation.dto.TrainingResponse;
import com.manhnv.capstonebakerai.recommendation.engine.CommunityStats;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.*;
import com.manhnv.capstonebakerai.recommendation.engine.Scorer;
import com.manhnv.capstonebakerai.recommendation.exception.RecommendationErrorCode;
import com.manhnv.capstonebakerai.recommendation.knowledge.entity.RecommendationModel;
import com.manhnv.capstonebakerai.recommendation.knowledge.repository.RecommendationModelRepository;
import com.manhnv.capstonebakerai.recommendation.repository.RecommendationDataLoader;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.*;

import static com.manhnv.capstonebakerai.recommendation.engine.RecommendationFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for RecommendationAdminService (train the model, knowledge base overview).
 * The real Scorer and LogisticRegression run on a small fixed data set; repositories and the cache service are mocked.
 * Each nested class is one sheet in Report5_Unit Test; UTCID numbers restart in every sheet.
 */
@ExtendWith(MockitoExtension.class)
public class RecommendationAdminServiceTest {

    @Mock RecommendationDataLoader dataLoader;
    @Mock RecommendationModelRepository modelRepository;
    @Mock RecommendationService recommendationService;
    @Mock TransactionTemplate transactionTemplate;
    @Mock EntityManager entityManager;

    private final RecommendationProperties properties = new RecommendationProperties();
    private RecommendationAdminService service;

    private final UUID admin = UUID.fromString("00000000-0000-0000-0000-00000000ad01");
    private final Weights defaults = new Weights(0.35, 0.20, 0.15, 0.15, 0.15);

    @BeforeEach
    void setUp() {
        service = new RecommendationAdminService(dataLoader, modelRepository, properties, recommendationService,
                new Scorer(), transactionTemplate);
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
    }

    private void transactionsRun() {
        when(transactionTemplate.execute(any())).thenAnswer(inv ->
                inv.<TransactionCallback<?>>getArgument(0).doInTransaction(mock(TransactionStatus.class)));
    }

    private static RecommendationModel model(int version, Weights weights) {
        RecommendationModel model = new RecommendationModel();
        model.setVersion(version);
        model.setWeights(weights);
        model.setActive(true);
        return model;
    }

    // ---------- training data ----------

    private static final UUID FLOUR = id(100), MATCHA = id(101), CHOCOLATE = id(102), YEAST = id(103);

    // 5 matcha cakes (id 301-305), 5 chocolate cookies (401-405) and 4 plain breads (1-4, the smallest ids).
    // 4 matcha lovers (5001-5004) each bookmark 4 matcha cakes, 4 chocolate lovers (5011-5014) 4 chocolate cookies.
    private static List<RecipeItem> trainingRecipes() {
        List<RecipeItem> recipes = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            recipes.add(recipe(id(300 + i), CAKE, DifficultyEnum.EASY, Map.of(FLOUR, "Bột mì", MATCHA, "Bột matcha")));
            recipes.add(recipe(id(400 + i), COOKIE, DifficultyEnum.MEDIUM, Map.of(FLOUR, "Bột mì", CHOCOLATE, "Sô cô la")));
        }
        for (int i = 1; i <= 4; i++) {
            recipes.add(recipe(id(i), BREAD, DifficultyEnum.HARD, Map.of(YEAST, "Men nở")));
        }
        return recipes;
    }

    private static List<Signal> trainingSignals() {
        List<Signal> signals = new ArrayList<>();
        for (int customer = 0; customer < 4; customer++) {
            for (int like = 0; like < 4; like++) {
                Instant at = daysAgo(50 - like * 10 - customer);
                signals.add(bookmark(id(5001 + customer), id(301 + (customer + like) % 5), at));
                signals.add(bookmark(id(5011 + customer), id(401 + (customer + like) % 5), at));
            }
        }
        return signals;
    }

    private static Snapshot trainingSnapshot() {
        return snapshot(trainingRecipes(), trainingSignals());
    }

    private void defaultsAre(Weights weights) {
        RecommendationProperties.DefaultWeights configured = properties.getDefaultWeights();
        configured.setContent(weights.content());
        configured.setSkill(weights.skill());
        configured.setHobby(weights.hobby());
        configured.setCollaborative(weights.collaborative());
        configured.setQuality(weights.quality());
    }

    private void smallMinimums() {
        properties.getTraining().setMinTestCustomers(5);
        properties.getTraining().setMinPositiveSamples(20);
    }

    private void saveReturnsTheModel() {
        when(modelRepository.saveAndFlush(any())).thenAnswer(inv -> {
            RecommendationModel saved = inv.getArgument(0);
            saved.setId(id(7777));
            return saved;
        });
    }

    private static void assertNotAccepted(Runnable call, RecommendationErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }

    /** Sheet "TrainRecommendationModel": train. */
    @Nested
    class TrainRecommendationModel {

        // UTCID01
        @Test
        void kBelowOne_shouldBeRejected() {
            assertNotAccepted(() -> service.train(0, admin), RecommendationErrorCode.INVALID_K);
            verifyNoInteractions(dataLoader, modelRepository);
        }

        // UTCID02
        @Test
        void kAboveTwenty_shouldBeRejected() {
            assertNotAccepted(() -> service.train(21, admin), RecommendationErrorCode.INVALID_K);
            verifyNoInteractions(dataLoader, modelRepository);
        }

        // UTCID03
        @Test
        void notEnoughData_shouldExplainWhatIsMissing() {
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());   // default minimums 20 and 100

            assertThatThrownBy(() -> service.train(10, admin))
                    .isInstanceOf(AppException.class)
                    .hasMessageStartingWith("Not enough data to train: need 20 customers with 3 or more liked recipes (have 8)"
                            + " and 100 liked recipes to learn from (have 24).")
                    .extracting(e -> ((AppException) e).getErrorCode())
                    .isEqualTo(RecommendationErrorCode.NOT_ENOUGH_TRAINING_DATA);
            verifyNoInteractions(transactionTemplate);
        }

        // UTCID04
        @Test
        void seedLikesAndLikesBeforeTheRecipeExisted_shouldBeIgnored() {
            List<RecipeItem> recipes = new ArrayList<>(trainingRecipes());
            recipes.add(new RecipeItem(id(500), "Bánh mới", CAKE, "Bánh bông lan", DifficultyEnum.EASY, daysAgo(30), Map.of()));
            List<Signal> signals = new ArrayList<>(trainingSignals());
            UUID late = id(6000);
            signals.add(bookmark(late, id(301), Instant.EPOCH));          // seed data without a real date
            signals.add(bookmark(late, id(500), daysAgo(40)));            // before the recipe was created
            signals.add(rating(late, id(401), 5, daysAgo(5)));            // the only real like
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(recipes, signals));

            assertThatThrownBy(() -> service.train(10, admin))
                    .hasMessageContaining("(have 8)")
                    .hasMessageContaining("(have 25)");
        }

        // UTCID05
        @Test
        void learnedWeightsBetterThanTheActiveModel_shouldBeSavedAndActivated() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            // Active v2 only looks at hobbies: every score is 0, so it always shows the 3 plain breads.
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model(2, new Weights(0, 0, 1, 0, 0))));
            when(modelRepository.findMaxVersion()).thenReturn(2);
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(3, admin);

            ArgumentCaptor<RecommendationModel> saved = ArgumentCaptor.forClass(RecommendationModel.class);
            verify(modelRepository).saveAndFlush(saved.capture());
            RecommendationModel model = saved.getValue();
            assertThat(response.active()).isTrue();
            assertThat(response.modelId()).isEqualTo(id(7777));
            assertThat(response.modelVersion()).isEqualTo(3);
            assertThat(response.positiveSamples()).isEqualTo(24);
            assertThat(response.trainingSamples()).isEqualTo(120);        // 4 random non-liked recipes per like
            assertThat(response.testCustomers()).isEqualTo(8);
            assertThat(response.k()).isEqualTo(3);
            assertThat(response.comparedWithVersion()).isEqualTo(2);
            assertThat(response.current().hitRate()).isZero();
            assertThat(response.trained().hitRate()).isGreaterThan(0);
            assertThat(response.note()).isEqualTo("Model mới tốt hơn model v2 đang dùng nên đã được kích hoạt.");
            double[] w = response.weights().toArray();
            assertThat(Arrays.stream(w).sum()).isCloseTo(1.0, within(0.001));
            assertThat(Arrays.stream(w).min().orElseThrow()).isGreaterThanOrEqualTo(0);
            assertThat(model.isActive()).isTrue();
            assertThat(model.getActivatedAt()).isNotNull();
            assertThat(model.getTrainedBy()).isEqualTo(admin);
            assertThat(model.getEvalK()).isEqualTo(3);
            assertThat(model.weights()).isEqualTo(response.weights());
            assertThat(model.getTrainedHitRate()).isEqualTo(response.trained().hitRate());
            verify(modelRepository).deactivateAll();
            verify(recommendationService).clearAll();
        }

        // UTCID06
        @Test
        void learnedWeightsTieWithTheActiveModel_shouldBeSavedButNotActivated() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            transactionsRun();
            saveReturnsTheModel();
            // Same data, same seed: training again gives the same weights. Make them the active v5.
            Weights learned = service.train(1, admin).weights();
            clearInvocations(modelRepository, recommendationService);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model(5, learned)));
            when(modelRepository.findMaxVersion()).thenReturn(5);

            TrainingResponse response = service.train(1, admin);

            assertThat(response.weights()).isEqualTo(learned);
            assertThat(response.trained()).isEqualTo(response.current());   // same Hit@k and MRR -> keep v5
            assertThat(response.comparedWithVersion()).isEqualTo(5);
            assertThat(response.active()).isFalse();
            assertThat(response.modelVersion()).isEqualTo(6);
            assertThat(response.note()).isEqualTo("Model mới không tốt hơn model v5 đang dùng nên chưa được kích hoạt;"
                    + " hệ thống giữ cấu hình đang dùng.");
            ArgumentCaptor<RecommendationModel> saved = ArgumentCaptor.forClass(RecommendationModel.class);
            verify(modelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isActive()).isFalse();
            verify(modelRepository, never()).deactivateAll();
            verify(recommendationService, never()).clearAll();
        }

        // UTCID17
        @Test
        void noActiveModelAndLearnedWeightsWorseThanDefaults_shouldBeSavedButNotActivated() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            when(modelRepository.findMaxVersion()).thenReturn(5);
            transactionsRun();
            saveReturnsTheModel();
            // On this data the learned weights always match the best defaults, so force them to lose:
            // ranking with anything other than the configured defaults shows nothing.
            Scorer scorer = spy(new Scorer());
            doAnswer(inv -> properties.defaultWeights().equals(inv.getArgument(1)) ? inv.callRealMethod() : List.of())
                    .when(scorer).rank(any(), any(), anyInt(), anyBoolean());
            RecommendationAdminService rigged = new RecommendationAdminService(dataLoader, modelRepository, properties,
                    recommendationService, scorer, transactionTemplate);

            TrainingResponse response = rigged.train(3, admin);

            assertThat(response.trained().hitRate()).isZero();
            assertThat(response.defaultWeights().hitRate()).isGreaterThan(0);
            assertThat(response.comparedWithVersion()).isNull();
            assertThat(response.current()).isEqualTo(response.defaultWeights());
            assertThat(response.active()).isFalse();
            assertThat(response.modelVersion()).isEqualTo(6);
            assertThat(response.note()).isEqualTo("Model mới không tốt hơn trọng số mặc định nên chưa được kích hoạt;"
                    + " hệ thống giữ cấu hình đang dùng.");
            ArgumentCaptor<RecommendationModel> saved = ArgumentCaptor.forClass(RecommendationModel.class);
            verify(modelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isActive()).isFalse();
            assertThat(saved.getValue().getActivatedAt()).isNull();
            verify(modelRepository, never()).deactivateAll();
            verify(recommendationService, never()).clearAll();
        }

        // UTCID07
        @Test
        void noActiveModel_shouldCompareWithTheDefaultWeights() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(20, admin);

            assertThat(response.defaultWeights()).isNotNull();
            assertThat(response.current()).isEqualTo(response.defaultWeights());
            assertThat(response.comparedWithVersion()).isNull();
            assertThat(response.note()).contains("trọng số mặc định");
            assertThat(response.k()).isEqualTo(20);
            assertThat(response.baseline().coverage()).isBetween(0.0, 1.0);
        }

        // UTCID08
        @Test
        void featuresThatSayNothing_shouldFailWithoutSaving() {
            // 2 customers x 3 likes, 40 days apart, recipes without ingredients/category/difficulty:
            // every recipe gets the same features, so no weight can be learned.
            properties.getTraining().setMinTestCustomers(2);
            properties.getTraining().setMinPositiveSamples(4);
            List<RecipeItem> recipes = new ArrayList<>();
            for (int i = 1; i <= 16; i++) {
                recipes.add(new RecipeItem(id(i), "Món " + i, null, null, null, LONG_AGO, Map.of()));
            }
            List<Signal> signals = new ArrayList<>();
            for (int like = 0; like < 3; like++) {
                signals.add(bookmark(id(5001), id(1 + like), daysAgo(400 - like * 80)));
                signals.add(bookmark(id(5002), id(4 + like), daysAgo(360 - like * 80)));
            }
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(recipes, signals));

            assertNotAccepted(() -> service.train(10, admin), RecommendationErrorCode.TRAINING_FAILED);
            verifyNoInteractions(transactionTemplate, recommendationService);
        }

        // UTCID09
        @Test
        void dataExactlyAtTheMinimum_shouldTrain() {
            properties.getTraining().setMinTestCustomers(8);
            properties.getTraining().setMinPositiveSamples(24);
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(10, admin);

            assertThat(response.testCustomers()).isEqualTo(8);
            assertThat(response.positiveSamples()).isEqualTo(24);
            assertThat(response.modelVersion()).isEqualTo(1);          // first model ever
            assertThat(response.finalLoss()).isEqualTo(0.361115);       // rounded to 6 decimals
        }

        // UTCID10
        @Test
        void sameHitRateButBetterMrr_shouldBeActivated() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            // Hobby-only active v2. With k = 20 every remaining recipe is shown, so both find every hidden like; only the position differs.
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model(2, new Weights(0, 0, 1, 0, 0))));
            when(modelRepository.findMaxVersion()).thenReturn(2);
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(20, admin);

            assertThat(response.trained().hitRate()).isEqualTo(1.0).isEqualTo(response.current().hitRate());
            assertThat(response.trained().mrr()).isGreaterThan(response.current().mrr());
            assertThat(response.active()).isTrue();
            verify(recommendationService).clearAll();
        }

        // UTCID11
        @Test
        void likesPerCustomer_shouldCountEachRecipeOnceAndNeedThreeToBeTested() {
            List<RecipeItem> recipes = trainingRecipes();
            UUID an = id(6001), binh = id(6002);
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(recipes, List.of(
                    bookmark(an, id(301), daysAgo(9)), rating(an, id(301), 5, daysAgo(8)),   // one like
                    rating(an, id(302), 3, daysAgo(7)),                                       // not a like
                    bookmark(an, id(303), daysAgo(6)),                                        // an: 2 likes
                    bookmark(binh, id(401), daysAgo(9)), bookmark(binh, id(402), daysAgo(8)),
                    rating(binh, id(403), 4, daysAgo(7)))));                                  // binh: 3 likes

            assertThatThrownBy(() -> service.train(10, admin))
                    .hasMessageContaining("(have 1)")          // only binh is a test customer
                    .hasMessageContaining("(have 4)");         // an's 2 + binh's first 2
        }

        // UTCID12
        @Test
        void smallCatalog_shouldUseFewerNegatives() {
            // 6 recipes: an likes 3 matcha cakes, binh 3 chocolate cookies -> only 3 unseen recipes per like.
            properties.getTraining().setMinTestCustomers(2);
            properties.getTraining().setMinPositiveSamples(4);
            List<RecipeItem> recipes = trainingRecipes().stream()
                    .filter(r -> List.of(id(301), id(302), id(303), id(401), id(402), id(403)).contains(r.id())).toList();
            UUID an = id(6001), binh = id(6002);
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(recipes, List.of(
                    bookmark(an, id(301), daysAgo(9)), bookmark(an, id(302), daysAgo(7)), bookmark(an, id(303), daysAgo(5)),
                    bookmark(binh, id(401), daysAgo(8)), bookmark(binh, id(402), daysAgo(6)), bookmark(binh, id(403), daysAgo(4)))));
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(3, admin);

            assertThat(response.positiveSamples()).isEqualTo(4);
            assertThat(response.trainingSamples()).isEqualTo(16);       // 4 x (1 + 3)
            assertThat(response.testCustomers()).isEqualTo(2);
        }

        // UTCID13
        @Test
        void recipeOnlyViewedBeforeTheLike_canStillBeANegative() {
            // Same 6 recipes as UTCID12, but an viewed binh's cookie 401 before liking 302.
            // Only liked recipes are kept out of the negatives, so a view changes nothing -> still 16 samples.
            properties.getTraining().setMinTestCustomers(2);
            properties.getTraining().setMinPositiveSamples(4);
            List<RecipeItem> recipes = trainingRecipes().stream()
                    .filter(r -> List.of(id(301), id(302), id(303), id(401), id(402), id(403)).contains(r.id())).toList();
            UUID an = id(6001), binh = id(6002);
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(recipes, List.of(
                    bookmark(an, id(301), daysAgo(9)), view(an, id(401), daysAgo(8)),
                    bookmark(an, id(302), daysAgo(7)), bookmark(an, id(303), daysAgo(5)),
                    bookmark(binh, id(401), daysAgo(8)), bookmark(binh, id(402), daysAgo(6)), bookmark(binh, id(403), daysAgo(4)))));
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(3, admin);

            assertThat(response.positiveSamples()).isEqualTo(4);
            assertThat(response.trainingSamples()).isEqualTo(16);
        }

        // UTCID14
        @Test
        void likesOfRecipesNoLongerPublished_shouldNotBeCounted() {
            List<Signal> signals = new ArrayList<>(trainingSignals());
            signals.add(bookmark(id(5001), id(999), daysAgo(1)));         // a test customer likes a hidden recipe
            UUID hiddenFan = id(6000);
            signals.add(bookmark(hiddenFan, id(997), daysAgo(9)));
            signals.add(bookmark(hiddenFan, id(998), daysAgo(8)));
            signals.add(rating(hiddenFan, id(999), 5, daysAgo(7)));       // 3 likes, all of hidden recipes
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(trainingRecipes(), signals));

            assertThatThrownBy(() -> service.train(10, admin))
                    .hasMessageContaining("(have 8)")                    // counts unchanged
                    .hasMessageContaining("(have 24)");
        }

        // UTCID15
        @Test
        void evaluation_shouldReportHitRateMrrAndCoverage() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            // Hobby-only active v2 always shows breads 1, 2, 3: never the hidden like, 3 of 14 recipes covered.
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model(2, new Weights(0, 0, 1, 0, 0))));
            when(modelRepository.findMaxVersion()).thenReturn(2);
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(3, admin);

            assertThat(response.current()).isEqualTo(new Metrics(0, 0, 0.2143));
            for (Metrics metrics : List.of(response.baseline(), response.defaultWeights(), response.trained(), response.current())) {
                assertThat(metrics.hitRate()).isBetween(0.0, 1.0);
                assertThat(metrics.mrr()).isBetween(0.0, metrics.hitRate());
                assertThat(metrics.coverage()).isBetween(0.0, 1.0);
            }
        }

        // UTCID16
        @Test
        void noAdminId_shouldStillSaveTheModel() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            transactionsRun();
            saveReturnsTheModel();

            TrainingResponse response = service.train(10, null);

            ArgumentCaptor<RecommendationModel> saved = ArgumentCaptor.forClass(RecommendationModel.class);
            verify(modelRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getTrainedBy()).isNull();
            assertThat(saved.getValue().getTrainedAt()).isNotNull();
            assertThat(response.modelId()).isEqualTo(id(7777));
        }

        // UTCID18
        @Test
        void learnedWeightsBetterThanDefaultsButWorseThanTheActiveModel_shouldNotBeActivated() {
            smallMinimums();
            when(dataLoader.loadSnapshot()).thenReturn(trainingSnapshot());
            transactionsRun();
            saveReturnsTheModel();
            Weights learned = service.train(3, admin).weights();          // same data, same seed -> same weights again
            clearInvocations(modelRepository, recommendationService);
            // Hobby-only defaults never find the hidden like. Active v4 is the learned model with a tiny change,
            // so it ranks like the learned one; the new model's lists are shown upside down, so it finds the
            // same likes lower in the list (same Hit@3, lower MRR).
            defaultsAre(new Weights(0, 0, 1, 0, 0));
            Weights activeWeights = new Weights(learned.content() + 0.0001, learned.skill(), learned.hobby(),
                    learned.collaborative(), learned.quality());
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model(4, activeWeights)));
            when(modelRepository.findMaxVersion()).thenReturn(4);
            Scorer scorer = spy(new Scorer());
            doAnswer(inv -> {
                @SuppressWarnings("unchecked")
                List<ScoredRecipe> real = (List<ScoredRecipe>) inv.callRealMethod();
                return learned.equals(inv.getArgument(1)) ? real.reversed() : real;
            }).when(scorer).rank(any(), any(), anyInt(), anyBoolean());
            RecommendationAdminService rigged = new RecommendationAdminService(dataLoader, modelRepository, properties,
                    recommendationService, scorer, transactionTemplate);

            TrainingResponse response = rigged.train(3, admin);

            assertThat(response.trained().hitRate()).isGreaterThan(response.defaultWeights().hitRate());
            assertThat(response.trained().hitRate()).isEqualTo(response.current().hitRate());
            assertThat(response.trained().mrr()).isLessThan(response.current().mrr());
            assertThat(response.comparedWithVersion()).isEqualTo(4);
            assertThat(response.active()).isFalse();
            assertThat(response.modelVersion()).isEqualTo(5);
            assertThat(response.note()).isEqualTo("Model mới không tốt hơn model v4 đang dùng nên chưa được kích hoạt;"
                    + " hệ thống giữ cấu hình đang dùng.");
            verify(modelRepository, never()).deactivateAll();
            verify(recommendationService, never()).clearAll();
        }
    }

    /** Sheet "GetRecommendationKnowledge": knowledge. */
    @Nested
    class GetRecommendationKnowledge {

        @Mock TypedQuery<Long> ingredientQuery;
        @Mock TypedQuery<Long> aliasQuery;

        private final UUID japanese = id(500);
        private final UUID vegan = id(501);

        // Same data as CommunityStatsTest.LearnHobbyCategory: "Làm bánh Nhật" holders like cakes (score 0.1818).
        private Snapshot hobbySnapshot(Map<UUID, String> hobbyNames) {
            UUID h1 = id(1), h2 = id(2), o1 = id(3), o2 = id(4);
            UUID k1 = id(10), k2 = id(11), k3 = id(12), k4 = id(13), b1 = id(20), b2 = id(21), b3 = id(22);
            List<RecipeItem> recipes = List.of(recipe(k1, CAKE), recipe(k2, CAKE), recipe(k3, CAKE), recipe(k4, CAKE),
                    recipe(b1, BREAD), recipe(b2, BREAD), recipe(b3, BREAD), recipe(id(30), COOKIE));
            List<Signal> signals = List.of(
                    bookmark(h1, k1, daysAgo(5)), bookmark(h1, k2, daysAgo(5)), bookmark(h1, k3, daysAgo(5)),
                    bookmark(h2, k1, daysAgo(5)), bookmark(h2, k2, daysAgo(5)), bookmark(h2, b1, daysAgo(5)),
                    bookmark(o1, k4, daysAgo(5)), bookmark(o1, b1, daysAgo(5)), bookmark(o1, b2, daysAgo(5)), bookmark(o1, b3, daysAgo(5)),
                    bookmark(o2, b2, daysAgo(5)), bookmark(o2, b3, daysAgo(5)), view(o2, k1, daysAgo(5)));
            return Snapshot.of(recipes, signals, Map.of(),
                    Map.of(h1, Set.of(japanese), h2, Set.of(japanese), o2, Set.of(vegan)), skillFit(), hobbyNames, NOW);
        }

        private void countsReady(long ingredients, long aliases) {
            when(entityManager.createQuery(contains("RecipeIngredient"), eq(Long.class))).thenReturn(ingredientQuery);
            when(entityManager.createQuery(contains("IngredientAlias"), eq(Long.class))).thenReturn(aliasQuery);
            when(ingredientQuery.getSingleResult()).thenReturn(ingredients);
            when(aliasQuery.getSingleResult()).thenReturn(aliases);
        }

        // UTCID01
        @Test
        void shouldSummariseStoredAndLearnedKnowledgeAndTheActiveModel() {
            Snapshot snapshot = hobbySnapshot(Map.of(japanese, "Làm bánh Nhật", vegan, "Ăn chay"));
            when(recommendationService.currentSnapshot()).thenReturn(snapshot);
            when(recommendationService.currentStats()).thenReturn(CommunityStats.compute(snapshot, NOW));
            Map<SkillLevel, Map<DifficultyEnum, Double>> table = new LinkedHashMap<>();
            table.put(SkillLevel.BEGINNER, new LinkedHashMap<>(Map.of(DifficultyEnum.EASY, 1.0)));
            table.get(SkillLevel.BEGINNER).put(DifficultyEnum.HARD, 0.2);
            when(dataLoader.skillFit()).thenReturn(table);
            Weights trained = new Weights(0.4, 0.1, 0.1, 0.3, 0.1);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model(4, trained)));
            countsReady(15, 40);

            KnowledgeResponse response = service.knowledge();

            assertThat(response.ingredients()).isEqualTo(15);
            assertThat(response.ingredientAliases()).isEqualTo(40);
            assertThat(response.publishedRecipes()).isEqualTo(8);
            assertThat(response.likes()).isEqualTo(12);                    // the view is not a like
            assertThat(response.skillFit()).containsExactly(
                    new KnowledgeResponse.SkillFit(SkillLevel.BEGINNER, DifficultyEnum.EASY, 1.0),
                    new KnowledgeResponse.SkillFit(SkillLevel.BEGINNER, DifficultyEnum.HARD, 0.2));
            assertThat(response.learnedHobbies()).containsExactly(
                    new KnowledgeResponse.LearnedHobby("Làm bánh Nhật", 6,
                            List.of(new KnowledgeResponse.LearnedCategory("Bánh bông lan", 5, 1.3636, 0.1818))),
                    new KnowledgeResponse.LearnedHobby("Ăn chay", 2, List.of()));
            assertThat(response.activeModelVersion()).isEqualTo(4);
            assertThat(response.weightsInUse()).isEqualTo(trained);
            verify(ingredientQuery).setParameter("published", RecipeStatus.PUBLISHED);
            verify(aliasQuery, never()).setParameter(anyString(), any());
        }

        // UTCID02
        @Test
        void noActiveModelAndNoHobbies_shouldShowDefaultWeightsAndNoLearnedHobbies() {
            Snapshot snapshot = snapshot(List.of(), List.of());
            when(recommendationService.currentSnapshot()).thenReturn(snapshot);
            when(recommendationService.currentStats()).thenReturn(CommunityStats.compute(snapshot, NOW));
            when(dataLoader.skillFit()).thenReturn(Map.of());
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            countsReady(0, 0);

            KnowledgeResponse response = service.knowledge();

            assertThat(response.activeModelVersion()).isNull();
            assertThat(response.weightsInUse()).isEqualTo(defaults);
            assertThat(response.learnedHobbies()).isEmpty();
            assertThat(response.skillFit()).isEmpty();
            assertThat(response.publishedRecipes()).isZero();
            assertThat(response.likes()).isZero();
            assertThat(response.ingredients()).isZero();
        }

        // UTCID03
        @Test
        void hobbiesWithoutAnyLikes_shouldBeListedWithZeroLikes() {
            Snapshot snapshot = Snapshot.of(List.of(recipe(id(10), CAKE)), List.of(view(id(1), id(10), daysAgo(1))), Map.of(),
                    Map.of(id(1), Set.of(japanese)), skillFit(), Map.of(japanese, "Làm bánh Nhật"), NOW);
            when(recommendationService.currentSnapshot()).thenReturn(snapshot);
            when(recommendationService.currentStats()).thenReturn(CommunityStats.compute(snapshot, NOW));
            when(dataLoader.skillFit()).thenReturn(Map.of());
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            countsReady(3, 0);

            KnowledgeResponse response = service.knowledge();

            assertThat(response.learnedHobbies()).containsExactly(new KnowledgeResponse.LearnedHobby("Làm bánh Nhật", 0, List.of()));
            assertThat(response.likes()).isZero();
            assertThat(response.publishedRecipes()).isEqualTo(1);
        }

        // UTCID04
        @Test
        void hobbyWithTwoLearnedCategories_shouldListThemStrongestFirst() {
            // Holder likes 4 cookies + 2 cakes; another customer likes 2 cookies, 2 cakes, 14 breads (24 likes).
            List<RecipeItem> recipes = new ArrayList<>();
            List<Signal> signals = new ArrayList<>();
            UUID holder = id(1), other = id(2);
            for (int i = 0; i < 6; i++) {
                recipes.add(recipe(id(100 + i), COOKIE));
                signals.add(bookmark(i < 4 ? holder : other, id(100 + i), daysAgo(5)));
            }
            for (int i = 0; i < 4; i++) {
                recipes.add(recipe(id(200 + i), CAKE));
                signals.add(bookmark(i < 2 ? holder : other, id(200 + i), daysAgo(5)));
            }
            for (int i = 0; i < 14; i++) {
                recipes.add(recipe(id(300 + i), BREAD));
                signals.add(bookmark(other, id(300 + i), daysAgo(5)));
            }
            Snapshot snapshot = Snapshot.of(recipes, signals, Map.of(), Map.of(holder, Set.of(japanese)), skillFit(),
                    Map.of(japanese, "Làm bánh Nhật"), NOW);
            when(recommendationService.currentSnapshot()).thenReturn(snapshot);
            when(recommendationService.currentStats()).thenReturn(CommunityStats.compute(snapshot, NOW));
            when(dataLoader.skillFit()).thenReturn(Map.of());
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            countsReady(0, 0);

            KnowledgeResponse response = service.knowledge();

            assertThat(response.learnedHobbies()).containsExactly(new KnowledgeResponse.LearnedHobby("Làm bánh Nhật", 6, List.of(
                    new KnowledgeResponse.LearnedCategory("Bánh quy", 4, 1.9091, 0.4545),
                    new KnowledgeResponse.LearnedCategory("Bánh bông lan", 2, 1.5455, 0.2727))));
            assertThat(response.likes()).isEqualTo(24);
        }
    }
}
