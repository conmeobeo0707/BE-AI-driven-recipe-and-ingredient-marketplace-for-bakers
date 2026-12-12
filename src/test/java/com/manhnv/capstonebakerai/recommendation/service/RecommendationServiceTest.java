package com.manhnv.capstonebakerai.recommendation.service;

import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeInteractionType;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recommendation.config.RecommendationProperties;
import com.manhnv.capstonebakerai.recommendation.dto.RecipeRecommendationResponse;
import com.manhnv.capstonebakerai.recommendation.engine.RecommendationData.*;
import com.manhnv.capstonebakerai.recommendation.engine.Scorer;
import com.manhnv.capstonebakerai.recommendation.event.CustomerProfileChangedEvent;
import com.manhnv.capstonebakerai.recommendation.event.RecipeInteractionDeletedEvent;
import com.manhnv.capstonebakerai.recommendation.event.RecipeInteractionRecordedEvent;
import com.manhnv.capstonebakerai.recommendation.knowledge.entity.RecommendationModel;
import com.manhnv.capstonebakerai.recommendation.knowledge.repository.RecommendationModelRepository;
import com.manhnv.capstonebakerai.recommendation.repository.RecommendationDataLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.manhnv.capstonebakerai.recommendation.engine.RecommendationFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for RecommendationService (recommendations for the logged-in customer and its 5-minute caches).
 * The Scorer is mocked: its own behaviour is covered by ScorerTest.
 * Each nested class is one sheet in Report5_Unit Test; UTCID numbers restart in every sheet.
 */
@ExtendWith(MockitoExtension.class)
public class RecommendationServiceTest {

    @Mock CustomerRepository customerRepository;
    @Mock RecipeRepository recipeRepository;
    @Mock RecommendationDataLoader dataLoader;
    @Mock RecommendationModelRepository modelRepository;
    @Mock Scorer scorer;

    private final RecommendationProperties properties = new RecommendationProperties();
    private RecommendationService service;

    private final UUID userId = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private final UUID customerId = id(1);
    private final UUID r1 = id(10);
    private final UUID r2 = id(11);
    private final UUID r3 = id(12);
    private final Weights defaults = new Weights(0.35, 0.20, 0.15, 0.15, 0.15);

    @BeforeEach
    void setUp() {
        service = new RecommendationService(customerRepository, recipeRepository, dataLoader, modelRepository, properties, scorer);
    }

    private void customerExists(UUID user, UUID customer) {
        Customer entity = new Customer();
        entity.setId(customer);
        when(customerRepository.findByUser_UserId(user)).thenReturn(Optional.of(entity));
    }

    private static Recipe published(UUID id, String title) {
        return Recipe.builder().id(id).title(title).recipeStatus(RecipeStatus.PUBLISHED).build();
    }

    private static ScoredRecipe scored(UUID id, double score, String reason) {
        return new ScoredRecipe(id, score, new Features(0, 0, 0, 0, 0), List.of(reason));
    }

    // Snapshot, customer and ranking used by most tests: r1 > r2 > r3.
    private void rankingReady(Weights weights) {
        rankingReady(weights, snapshot(List.of(), List.of()));
    }

    private void rankingReady(Weights weights, Snapshot loaded) {
        when(dataLoader.loadSnapshot()).thenReturn(loaded);
        when(dataLoader.loadCustomer(any())).thenAnswer(inv -> new CustomerData(inv.getArgument(0), null, Set.of(), List.of()));
        when(scorer.rank(any(), eq(weights), eq(RecommendationService.MAX_COUNT), eq(true))).thenReturn(List.of(
                scored(r1, 0.91, "Phù hợp trình độ người mới"),
                scored(r2, 0.75, "Đang được nhiều người quan tâm"),
                scored(r3, 0.40, "Gợi ý nổi bật dành cho bạn")));
    }

    private void allPublished() {
        when(recipeRepository.findByIdInAndRecipeStatus(anyList(), eq(RecipeStatus.PUBLISHED))).thenAnswer(inv -> {
            List<UUID> ids = inv.getArgument(0);
            return ids.stream().map(id -> published(id, "Recipe " + id.getLeastSignificantBits())).toList();
        });
    }

    /** Sheet "RecommendRecipes": recommend. */
    @Nested
    class RecommendRecipes {

        // UTCID01
        @Test
        void noCustomerProfile_shouldThrowNotFound() {
            when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.recommend(userId, 10))
                    .isInstanceOf(AppException.class)
                    .extracting(e -> ((AppException) e).getErrorCode())
                    .isEqualTo(CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
            verifyNoInteractions(dataLoader, scorer, recipeRepository);
        }

        // UTCID02
        @Test
        void noActiveModel_shouldUseDefaultWeightsAndReturnTheTopCount() {
            customerExists(userId, customerId);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            rankingReady(defaults);
            allPublished();

            RecipeRecommendationResponse response = service.recommend(userId, 2);

            assertThat(response.modelVersion()).isNull();
            assertThat(UUID.fromString(response.recommId())).isNotNull();
            assertThat(response.recipes()).hasSize(2);
            assertThat(response.recipes().get(0).recipe().getId()).isEqualTo(r1);
            assertThat(response.recipes().get(0).recipe().getTitle()).isEqualTo("Recipe 10");
            assertThat(response.recipes().get(0).score()).isEqualTo(0.91);
            assertThat(response.recipes().get(0).reasons()).containsExactly("Phù hợp trình độ người mới");
            assertThat(response.recipes().get(1).recipe().getId()).isEqualTo(r2);
            verify(recipeRepository).findByIdInAndRecipeStatus(List.of(r1, r2), RecipeStatus.PUBLISHED);
            verify(dataLoader).loadCustomer(customerId);
        }

        // UTCID03
        @Test
        void activeModel_shouldUseItsWeightsAndVersion() {
            customerExists(userId, customerId);
            RecommendationModel model = new RecommendationModel();
            model.setVersion(3);
            Weights trained = new Weights(0.5, 0.1, 0.1, 0.2, 0.1);
            model.setWeights(trained);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.of(model));
            rankingReady(trained);
            allPublished();

            RecipeRecommendationResponse response = service.recommend(userId, 20);

            assertThat(response.modelVersion()).isEqualTo(3);
            assertThat(response.recipes()).extracting(item -> item.recipe().getId()).containsExactly(r1, r2, r3);
        }

        // UTCID04
        @Test
        void recipeHiddenAfterRanking_shouldBeLeftOutAndOrderKept() {
            customerExists(userId, customerId);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            rankingReady(defaults);
            // r2 was hidden; the repository returns the rest in another order.
            when(recipeRepository.findByIdInAndRecipeStatus(anyList(), eq(RecipeStatus.PUBLISHED)))
                    .thenReturn(List.of(published(r3, "C"), published(r1, "A")));

            RecipeRecommendationResponse response = service.recommend(userId, 3);

            assertThat(response.recipes()).extracting(item -> item.recipe().getId()).containsExactly(r1, r3);
        }

        // UTCID05
        @Test
        void secondRequestWithinFiveMinutes_shouldReuseTheRankedList() {
            customerExists(userId, customerId);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            rankingReady(defaults);
            allPublished();

            RecipeRecommendationResponse first = service.recommend(userId, 1);
            RecipeRecommendationResponse second = service.recommend(userId, 3);

            assertThat(second.recommId()).isEqualTo(first.recommId());
            assertThat(second.recipes()).hasSize(3);
            verify(dataLoader, times(1)).loadCustomer(customerId);
            verify(scorer, times(1)).rank(any(), any(), anyInt(), anyBoolean());
            verify(recipeRepository, times(2)).findByIdInAndRecipeStatus(anyList(), any());   // re-read every time
        }

        // UTCID06
        @Test
        void nothingToRecommend_shouldReturnAnEmptyList() {
            customerExists(userId, customerId);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(List.of(), List.of()));
            when(scorer.rank(any(), any(), anyInt(), anyBoolean())).thenReturn(List.of());

            RecipeRecommendationResponse response = service.recommend(userId, 10);

            assertThat(response.recipes()).isEmpty();
            assertThat(response.recommId()).isNotBlank();
        }
    }

    // A ranked list can be served to the customer (and to a second customer when needed).
    private void listReady() {
        customerExists(userId, customerId);
        when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
        rankingReady(defaults);
        allPublished();
    }

    /** Sheet "OnInteractionRecorded": onInteractionRecorded. */
    @Nested
    class OnInteractionRecorded {

        private RecipeInteractionRecordedEvent event(UUID customer) {
            return new RecipeInteractionRecordedEvent(UUID.randomUUID(), customer, r1,
                    RecipeInteractionType.BOOKMARK, null, "recomm-1", NOW);
        }

        // UTCID01
        @Test
        void sameCustomer_shouldDropTheirListButKeepTheSnapshot() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.onInteractionRecorded(event(customerId));

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(before);
            verify(dataLoader, times(2)).loadCustomer(customerId);
            verify(dataLoader, times(1)).loadSnapshot();
        }

        // UTCID02
        @Test
        void anotherCustomer_shouldKeepTheList() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.onInteractionRecorded(event(id(2)));

            assertThat(service.recommend(userId, 3).recommId()).isEqualTo(before);
            verify(dataLoader, times(1)).loadCustomer(customerId);
        }
    }

    /** Sheet "OnInteractionDeleted": onInteractionDeleted. */
    @Nested
    class OnInteractionDeleted {

        // UTCID01
        @Test
        void sameCustomer_shouldDropTheirList() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.onInteractionDeleted(new RecipeInteractionDeletedEvent(customerId, r1, RecipeInteractionType.RATING));

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(before);
            verify(dataLoader, times(2)).loadCustomer(customerId);
        }

        // UTCID02
        @Test
        void anotherCustomer_shouldKeepTheList() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.onInteractionDeleted(new RecipeInteractionDeletedEvent(id(2), r1, RecipeInteractionType.BOOKMARK));

            assertThat(service.recommend(userId, 3).recommId()).isEqualTo(before);
        }
    }

    /** Sheet "OnProfileChanged": onProfileChanged. */
    @Nested
    class OnProfileChanged {

        // UTCID01
        @Test
        void sameCustomer_shouldDropTheirList() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.onProfileChanged(new CustomerProfileChangedEvent(customerId));

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(before);
            verify(dataLoader, times(2)).loadCustomer(customerId);
        }

        // UTCID02
        @Test
        void anotherCustomer_shouldKeepTheList() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.onProfileChanged(new CustomerProfileChangedEvent(id(2)));

            assertThat(service.recommend(userId, 3).recommId()).isEqualTo(before);
            verify(dataLoader, times(1)).loadCustomer(customerId);
        }
    }

    /** Sheet "OnRecommendationDataChanged": onDataChanged. */
    @Nested
    class OnRecommendationDataChanged {

        // UTCID01
        @Test
        void listsCached_shouldReloadOnlyTheCatalogAndRerankEveryCustomer() {
            listReady();
            UUID otherUser = UUID.randomUUID();
            customerExists(otherUser, id(2));
            String mine = service.recommend(userId, 3).recommId();
            String theirs = service.recommend(otherUser, 3).recommId();

            service.onDataChanged(new RecommendationDataChangedEvent());

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(mine);
            assertThat(service.recommend(otherUser, 3).recommId()).isNotEqualTo(theirs);
            // The heavy community load (everyone's signals) is not read again; only the catalog is.
            verify(dataLoader, times(1)).loadSnapshot();
            verify(dataLoader, times(1)).loadCatalog();
        }

        // UTCID02
        @Test
        void nothingCached_shouldLoadOnceOnTheNextRequest() {
            listReady();

            service.onDataChanged(new RecommendationDataChangedEvent());
            service.recommend(userId, 3);

            // The full load brings a fresh catalog with it: no second read.
            verify(dataLoader, times(1)).loadSnapshot();
            verify(dataLoader, never()).loadCatalog();
        }

        // UTCID03
        @Test
        void catalogEdited_shouldServeTheNewRecipesAndKeepTheCommunityStats() {
            Snapshot loaded = snapshot(List.of(recipe(r1, CAKE)), List.of(rating(id(2), r1, 5, daysAgo(1))));
            when(dataLoader.loadSnapshot()).thenReturn(loaded);
            var stats = service.currentStats();
            List<RecipeItem> edited = List.of(recipe(r1, CAKE), recipe(r2, CAKE));
            when(dataLoader.loadCatalog()).thenReturn(edited);

            service.onDataChanged(new RecommendationDataChangedEvent());

            Snapshot current = service.currentSnapshot();
            assertThat(current.recipes()).isEqualTo(edited);
            assertThat(current.recipesById()).containsOnlyKeys(r1, r2);
            assertThat(current.signals()).isEqualTo(loaded.signals());
            assertThat(current.customers()).isEqualTo(loaded.customers());
            assertThat(service.currentStats()).isSameAs(stats);
            verify(dataLoader, times(1)).loadSnapshot();
            verify(dataLoader, times(1)).loadCatalog();
        }

        // UTCID04
        @Test
        void listsCached_shouldRerankAgainstTheNewCatalog() {
            listReady();
            service.recommend(userId, 3);
            List<RecipeItem> edited = List.of(recipe(r1, CAKE), recipe(r2, CAKE));
            when(dataLoader.loadCatalog()).thenReturn(edited);

            service.onDataChanged(new RecommendationDataChangedEvent());
            service.recommend(userId, 3);

            var snapshots = org.mockito.ArgumentCaptor.forClass(Snapshot.class);
            verify(scorer, times(2)).prepare(snapshots.capture(), any(), any(), any());
            assertThat(snapshots.getAllValues().get(0).recipes()).isEmpty();
            assertThat(snapshots.getAllValues().get(1).recipes()).isEqualTo(edited);
        }

        // An ingredient-level event: flour is in the cached catalog (recipe r1), matcha is in no published recipe.
        private final UUID flour = id(100);
        private final UUID matcha = id(101);

        private void listReadyWithFlourRecipe() {
            customerExists(userId, customerId);
            when(modelRepository.findFirstByActiveTrue()).thenReturn(Optional.empty());
            rankingReady(defaults, snapshot(List.of(recipe(r1, CAKE, DifficultyEnum.EASY, Map.of(flour, "Bột mì"))), List.of()));
            allPublished();
        }

        // UTCID05
        @Test
        void ingredientInAPublishedRecipe_shouldReloadTheCatalogAndRerank() {
            listReadyWithFlourRecipe();
            String before = service.recommend(userId, 3).recommId();
            when(dataLoader.loadCatalog()).thenReturn(List.of(recipe(r1, CAKE)));

            service.onDataChanged(new RecommendationDataChangedEvent(flour));

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(before);
            verify(dataLoader, times(1)).loadCatalog();
        }

        // UTCID06
        @Test
        void ingredientInNoPublishedRecipe_shouldKeepEveryCache() {
            listReadyWithFlourRecipe();
            String before = service.recommend(userId, 3).recommId();

            service.onDataChanged(new RecommendationDataChangedEvent(matcha));

            // Checked against the cached catalog: no database read, the same list is served.
            assertThat(service.recommend(userId, 3).recommId()).isEqualTo(before);
            verify(dataLoader, times(1)).loadSnapshot();
            verify(dataLoader, never()).loadCatalog();
        }

        // UTCID07
        @Test
        void ingredientEventWithNothingCached_shouldLoadOnceOnTheNextRequest() {
            listReadyWithFlourRecipe();

            service.onDataChanged(new RecommendationDataChangedEvent(matcha));
            service.recommend(userId, 3);

            verify(dataLoader, times(1)).loadSnapshot();
            verify(dataLoader, never()).loadCatalog();
        }

        // UTCID08
        @Test
        void clearAllAfterAnEdit_shouldReloadEverything() {
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(List.of(recipe(r1, CAKE)), List.of()));
            service.currentSnapshot();
            service.onDataChanged(new RecommendationDataChangedEvent());

            service.clearAll();
            service.currentSnapshot();

            verify(dataLoader, times(2)).loadSnapshot();
            verify(dataLoader, never()).loadCatalog();
        }
    }

    /** Sheet "ClearRecommendationCache": clearAll. */
    @Nested
    class ClearRecommendationCache {

        // UTCID01
        @Test
        void listCached_shouldReloadTheSnapshotAndRerank() {
            listReady();
            String before = service.recommend(userId, 3).recommId();

            service.clearAll();

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(before);
            verify(dataLoader, times(2)).loadSnapshot();
        }

        // UTCID02
        @Test
        void twoCustomersCached_shouldRerankBoth() {
            listReady();
            UUID otherUser = UUID.randomUUID();
            customerExists(otherUser, id(2));
            String mine = service.recommend(userId, 3).recommId();
            String theirs = service.recommend(otherUser, 3).recommId();

            service.clearAll();

            assertThat(service.recommend(userId, 3).recommId()).isNotEqualTo(mine);
            assertThat(service.recommend(otherUser, 3).recommId()).isNotEqualTo(theirs);
            verify(dataLoader, times(2)).loadCustomer(customerId);
            verify(dataLoader, times(2)).loadCustomer(id(2));
        }

        // UTCID03
        @Test
        void nothingCached_shouldDoNothing() {
            assertThatCode(() -> service.clearAll()).doesNotThrowAnyException();
            verifyNoInteractions(dataLoader, scorer);
        }
    }

    /** Sheet "GetCurrentSnapshot": currentSnapshot (shared 5-minute cache). */
    @Nested
    class GetCurrentSnapshot {

        // UTCID01
        @Test
        void nothingCached_shouldLoadOnceAndReuse() {
            Snapshot snapshot = snapshot(List.of(recipe(r1, CAKE)), List.of());
            when(dataLoader.loadSnapshot()).thenReturn(snapshot);

            assertThat(service.currentSnapshot()).isSameAs(snapshot);
            assertThat(service.currentSnapshot()).isSameAs(snapshot);
            verify(dataLoader, times(1)).loadSnapshot();
        }

        // UTCID02
        @Test
        void twoCustomersRecommended_shouldReuseTheirSnapshot() {
            listReady();
            UUID otherUser = UUID.randomUUID();
            customerExists(otherUser, id(2));

            service.recommend(userId, 3);
            service.recommend(otherUser, 3);
            service.currentSnapshot();

            verify(dataLoader, times(1)).loadSnapshot();
        }

        // UTCID03
        @Test
        void afterClearAll_shouldLoadAFreshSnapshot() {
            Snapshot first = snapshot(List.of(), List.of());
            Snapshot second = snapshot(List.of(recipe(r1, CAKE)), List.of());
            when(dataLoader.loadSnapshot()).thenReturn(first, second);

            assertThat(service.currentSnapshot()).isSameAs(first);
            service.clearAll();

            assertThat(service.currentSnapshot()).isSameAs(second);
            assertThat(service.currentSnapshot().recipes()).hasSize(1);
        }
    }

    /** Sheet "GetCurrentStats": currentStats (community statistics of the cached snapshot). */
    @Nested
    class GetCurrentStats {

        // UTCID01
        @Test
        void nothingCached_shouldComputeFromTheLoadedSnapshotOnce() {
            when(dataLoader.loadSnapshot()).thenReturn(
                    snapshot(List.of(recipe(r1, CAKE)), List.of(rating(id(2), r1, 5, daysAgo(1)))));

            assertThat(service.currentStats().ratingCount(r1)).isEqualTo(1);
            assertThat(service.currentStats()).isSameAs(service.currentStats());
            verify(dataLoader, times(1)).loadSnapshot();
        }

        // UTCID02
        @Test
        void signalAtOrAfterLoadTime_shouldNotBeCounted() {
            // Statistics are cut at snapshot.loadedAt() (= NOW).
            when(dataLoader.loadSnapshot()).thenReturn(snapshot(List.of(recipe(r1, CAKE), recipe(r2, CAKE)), List.of(
                    rating(id(2), r1, 5, NOW), rating(id(3), r2, 4, NOW.plusSeconds(60)))));

            assertThat(service.currentStats().ratingCount(r1)).isZero();
            assertThat(service.currentStats().ratingCount(r2)).isZero();
        }

        // UTCID03
        @Test
        void afterClearAll_shouldComputeNewStats() {
            when(dataLoader.loadSnapshot()).thenReturn(
                    snapshot(List.of(recipe(r1, CAKE)), List.of()),
                    snapshot(List.of(recipe(r1, CAKE)), List.of(rating(id(2), r1, 4, daysAgo(1)))));

            assertThat(service.currentStats().ratingCount(r1)).isZero();
            service.clearAll();

            assertThat(service.currentStats().ratingCount(r1)).isEqualTo(1);
            assertThat(service.currentStats().ratingAverage(r1)).isEqualTo(4.0);
        }
    }
}
