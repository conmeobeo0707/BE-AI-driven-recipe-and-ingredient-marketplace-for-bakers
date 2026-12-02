package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.dto.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeInteractionResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeInteraction;
import com.manhnv.capstonebakerai.recipe.enums.RecipeInteractionType;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeInteractionErrorCode;
import com.manhnv.capstonebakerai.recipe.repository.RecipeBookmarkRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeInteractionRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRatingRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recommendation.event.RecipeInteractionDeletedEvent;
import com.manhnv.capstonebakerai.recommendation.event.RecipeInteractionRecordedEvent;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for RecipeInteractionServiceImpl (recipe interaction history: view, bookmark, rating).
 * Each nested class matches one sheet in Report5_Unit Test:
 * "RecordRecipeInteraction", "RecordRecipeView", "RemoveRecipeInteraction", "GetInteractionHistory".
 */
@ExtendWith(MockitoExtension.class)
public class RecipeInteractionServiceImplTest {

    @Mock RecipeInteractionRepository repository;
    @Mock CustomerRepository customerRepository;
    @Mock RecipeRepository recipeRepository;
    @Mock RecipeBookmarkRepository bookmarkRepository;
    @Mock RecipeRatingRepository ratingRepository;
    @Mock ApplicationEventPublisher eventPublisher;

    @InjectMocks RecipeInteractionServiceImpl service;

    private final UUID userId = UUID.randomUUID();
    private Customer customer;
    private Recipe croissant;
    private Recipe brownie;

    @BeforeEach
    void setUp() {
        customer = new Customer();
        customer.setId(UUID.randomUUID());
        croissant = Recipe.builder().id(UUID.randomUUID()).title("Croissant bơ").recipeStatus(RecipeStatus.PUBLISHED).build();
        brownie = Recipe.builder().id(UUID.randomUUID()).title("Brownie socola").recipeStatus(RecipeStatus.PUBLISHED).build();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ---------- helpers ----------

    private void authenticate() {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject(userId.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private void givenCurrentCustomer() {
        authenticate();
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(customer));
    }

    private static void assertAppException(ThrowingCallable call, ErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    /** Stubs the references and save; returns the saved row with a generated id. */
    private void givenSaveWorks() {
        when(customerRepository.getReferenceById(customer.getId())).thenReturn(customer);
        when(repository.save(any(RecipeInteraction.class))).thenAnswer(invocation -> {
            RecipeInteraction row = invocation.getArgument(0);
            row.setId(UUID.randomUUID());
            return row;
        });
    }

    private RecipeInteraction savedRow() {
        ArgumentCaptor<RecipeInteraction> captor = ArgumentCaptor.forClass(RecipeInteraction.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private RecipeInteractionRecordedEvent publishedRecordedEvent() {
        ArgumentCaptor<RecipeInteractionRecordedEvent> captor = ArgumentCaptor.forClass(RecipeInteractionRecordedEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    private RecipeInteraction row(Recipe recipe, RecipeInteractionType type, Integer score, Instant at) {
        RecipeInteraction row = new RecipeInteraction();
        row.setId(UUID.randomUUID());
        row.setCustomer(customer);
        row.setRecipe(recipe);
        row.setInteractionType(type);
        row.setRatingScore(score);
        row.setOccurredAt(at);
        return row;
    }

    @Nested
    class Record {

        // UTCID01
        @Test
        void record_ratingFromRecommendation_shouldSaveScoreTrimRecommIdAndPublishEvent() {
            givenSaveWorks();
            when(recipeRepository.getReferenceById(croissant.getId())).thenReturn(croissant);

            Instant before = Instant.now();
            service.record(customer.getId(), croissant.getId(), RecipeInteractionType.RATING, 4, "  rec-123  ");

            RecipeInteraction saved = savedRow();
            assertThat(saved.getCustomer()).isSameAs(customer);
            assertThat(saved.getRecipe()).isSameAs(croissant);
            assertThat(saved.getInteractionType()).isEqualTo(RecipeInteractionType.RATING);
            assertThat(saved.getRatingScore()).isEqualTo(4);
            assertThat(saved.getRecommId()).isEqualTo("rec-123");
            assertThat(saved.getOccurredAt()).isBetween(before, Instant.now());

            RecipeInteractionRecordedEvent event = publishedRecordedEvent();
            assertThat(event.interactionId()).isEqualTo(saved.getId());
            assertThat(event.customerId()).isEqualTo(customer.getId());
            assertThat(event.recipeId()).isEqualTo(croissant.getId());
            assertThat(event.type()).isEqualTo(RecipeInteractionType.RATING);
            assertThat(event.ratingScore()).isEqualTo(4);
            assertThat(event.recommId()).isEqualTo("rec-123");
            assertThat(event.occurredAt()).isEqualTo(saved.getOccurredAt());
        }

        // UTCID02
        @Test
        void record_bookmarkWithScore_shouldIgnoreTheScore() {
            givenSaveWorks();
            when(recipeRepository.getReferenceById(croissant.getId())).thenReturn(croissant);

            service.record(customer.getId(), croissant.getId(), RecipeInteractionType.BOOKMARK, 5, null);

            assertThat(savedRow().getRatingScore()).isNull();
            RecipeInteractionRecordedEvent event = publishedRecordedEvent();
            assertThat(event.type()).isEqualTo(RecipeInteractionType.BOOKMARK);
            assertThat(event.ratingScore()).isNull();
            assertThat(event.recommId()).isNull();
        }

        // UTCID03
        @Test
        void record_viewWithBlankRecommId_shouldStoreNullRecommId() {
            givenSaveWorks();
            when(recipeRepository.getReferenceById(croissant.getId())).thenReturn(croissant);

            service.record(customer.getId(), croissant.getId(), RecipeInteractionType.VIEW, null, "   ");

            RecipeInteraction saved = savedRow();
            assertThat(saved.getInteractionType()).isEqualTo(RecipeInteractionType.VIEW);
            assertThat(saved.getRecommId()).isNull();
            assertThat(publishedRecordedEvent().recommId()).isNull();
        }
    }

    @Nested
    class RecordView {

        // UTCID01
        @Test
        void recordView_publishedRecipeNotViewedRecently_shouldSaveViewAndPublishEvent() {
            givenCurrentCustomer();
            when(recipeRepository.findById(croissant.getId())).thenReturn(Optional.of(croissant));
            when(repository.existsByCustomer_IdAndRecipe_IdAndInteractionTypeAndOccurredAtAfter(
                    eq(customer.getId()), eq(croissant.getId()), eq(RecipeInteractionType.VIEW), any())).thenReturn(false);
            givenSaveWorks();
            when(recipeRepository.getReferenceById(croissant.getId())).thenReturn(croissant);

            service.recordViewForCurrentCustomer(croissant.getId(), "rec-9");

            RecipeInteraction saved = savedRow();
            assertThat(saved.getInteractionType()).isEqualTo(RecipeInteractionType.VIEW);
            assertThat(saved.getRatingScore()).isNull();
            assertThat(saved.getRecommId()).isEqualTo("rec-9");
            assertThat(publishedRecordedEvent().type()).isEqualTo(RecipeInteractionType.VIEW);
        }

        // UTCID02
        @Test
        void recordView_viewedWithinLast30Minutes_shouldNotSaveAgain() {
            givenCurrentCustomer();
            when(recipeRepository.findById(croissant.getId())).thenReturn(Optional.of(croissant));
            when(repository.existsByCustomer_IdAndRecipe_IdAndInteractionTypeAndOccurredAtAfter(
                    eq(customer.getId()), eq(croissant.getId()), eq(RecipeInteractionType.VIEW), any())).thenReturn(true);

            service.recordViewForCurrentCustomer(croissant.getId(), null);

            ArgumentCaptor<Instant> after = ArgumentCaptor.forClass(Instant.class);
            verify(repository).existsByCustomer_IdAndRecipe_IdAndInteractionTypeAndOccurredAtAfter(
                    eq(customer.getId()), eq(croissant.getId()), eq(RecipeInteractionType.VIEW), after.capture());
            assertThat(after.getValue()).isCloseTo(Instant.now().minus(Duration.ofMinutes(30)), within(Duration.ofSeconds(5)));
            verify(repository, never()).save(any());
            verifyNoInteractions(eventPublisher);
        }

        // UTCID03
        @Test
        void recordView_draftRecipe_shouldThrowRecipeNotFound() {
            givenCurrentCustomer();
            croissant.setRecipeStatus(RecipeStatus.DRAFT);
            when(recipeRepository.findById(croissant.getId())).thenReturn(Optional.of(croissant));

            assertAppException(() -> service.recordViewForCurrentCustomer(croissant.getId(), null),
                    RecipeInteractionErrorCode.RECIPE_NOT_FOUND);
            verify(repository, never()).save(any());
        }

        // UTCID04
        @Test
        void recordView_hiddenRecipe_shouldThrowRecipeNotFound() {
            givenCurrentCustomer();
            croissant.setRecipeStatus(RecipeStatus.HIDDEN);
            when(recipeRepository.findById(croissant.getId())).thenReturn(Optional.of(croissant));

            assertAppException(() -> service.recordViewForCurrentCustomer(croissant.getId(), null),
                    RecipeInteractionErrorCode.RECIPE_NOT_FOUND);
            verify(repository, never()).save(any());
        }

        // UTCID05
        @Test
        void recordView_recipeDoesNotExist_shouldThrowRecipeNotFound() {
            givenCurrentCustomer();
            UUID missing = UUID.randomUUID();
            when(recipeRepository.findById(missing)).thenReturn(Optional.empty());

            assertAppException(() -> service.recordViewForCurrentCustomer(missing, null),
                    RecipeInteractionErrorCode.RECIPE_NOT_FOUND);
            verify(repository, never()).save(any());
        }

        // UTCID06
        @Test
        void recordView_userWithoutCustomerProfile_shouldThrowCustomerNotFound() {
            authenticate();
            when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

            assertAppException(() -> service.recordViewForCurrentCustomer(croissant.getId(), null),
                    RecipeInteractionErrorCode.CUSTOMER_NOT_FOUND);
            verifyNoInteractions(recipeRepository, repository);
        }

        // UTCID07
        @Test
        void recordView_notAuthenticated_shouldThrowUnauthenticated() {
            assertAppException(() -> service.recordViewForCurrentCustomer(croissant.getId(), null),
                    CommonErrorCode.UNAUTHENTICATED);
            verifyNoInteractions(customerRepository, recipeRepository, repository);
        }
    }

    @Nested
    class Remove {

        private RecipeInteractionDeletedEvent publishedDeletedEvent() {
            ArgumentCaptor<RecipeInteractionDeletedEvent> captor = ArgumentCaptor.forClass(RecipeInteractionDeletedEvent.class);
            verify(eventPublisher).publishEvent(captor.capture());
            return captor.getValue();
        }

        // UTCID01
        @Test
        void remove_bookmark_shouldPublishDeletedEventAndKeepHistory() {
            service.remove(customer.getId(), croissant.getId(), RecipeInteractionType.BOOKMARK);

            assertThat(publishedDeletedEvent())
                    .isEqualTo(new RecipeInteractionDeletedEvent(customer.getId(), croissant.getId(), RecipeInteractionType.BOOKMARK));
            verifyNoInteractions(repository);
        }

        // UTCID02
        @Test
        void remove_rating_shouldPublishDeletedEventAndKeepHistory() {
            service.remove(customer.getId(), croissant.getId(), RecipeInteractionType.RATING);

            assertThat(publishedDeletedEvent())
                    .isEqualTo(new RecipeInteractionDeletedEvent(customer.getId(), croissant.getId(), RecipeInteractionType.RATING));
            verifyNoInteractions(repository);
        }

        // UTCID03
        @Test
        void remove_view_shouldDoNothing() {
            service.remove(customer.getId(), croissant.getId(), RecipeInteractionType.VIEW);

            verifyNoInteractions(eventPublisher, repository);
        }
    }

    @Nested
    class GetHistory {

        private final Instant now = Instant.parse("2026-11-25T10:00:00Z");

        private Page<RecipeInteraction> page(List<RecipeInteraction> rows, Pageable pageable, long total) {
            return new PageImpl<>(rows, pageable, total);
        }

        // UTCID01
        @Test
        void getHistory_allTypesWithOnlyViews_shouldMapPageAndLeaveActiveNull() {
            givenCurrentCustomer();
            Pageable pageable = PageRequest.of(1, 2);
            RecipeInteraction view = row(croissant, RecipeInteractionType.VIEW, null, now);
            view.setRecommId("rec-1");
            RecipeInteraction olderView = row(brownie, RecipeInteractionType.VIEW, null, now.minusSeconds(60));
            when(repository.findByCustomer_IdOrderByOccurredAtDesc(customer.getId(), pageable))
                    .thenReturn(page(List.of(view, olderView), pageable, 5));

            PageResponse<RecipeInteractionResponse> result = service.getCurrentCustomerHistory(null, pageable);

            assertThat(result.getTotalElements()).isEqualTo(5);
            assertThat(result.getTotalPages()).isEqualTo(3);
            assertThat(result.getCurrentPage()).isEqualTo(1);
            assertThat(result.getContent()).hasSize(2);
            RecipeInteractionResponse first = result.getContent().get(0);
            assertThat(first.getId()).isEqualTo(view.getId());
            assertThat(first.getType()).isEqualTo(RecipeInteractionType.VIEW);
            assertThat(first.getRecipeId()).isEqualTo(croissant.getId());
            assertThat(first.getRecipeTitle()).isEqualTo("Croissant bơ");
            assertThat(first.getRecommId()).isEqualTo("rec-1");
            assertThat(first.getOccurredAt()).isEqualTo(now);
            assertThat(result.getContent()).extracting(RecipeInteractionResponse::getActive).containsOnlyNulls();
            verifyNoInteractions(bookmarkRepository, ratingRepository);
            verify(repository, never()).findLatestIds(any(), anyCollection(), anyCollection());
        }

        // UTCID02
        @Test
        void getHistory_bookmarkFilter_shouldMarkOnlyTheLatestExistingBookmarkActive() {
            givenCurrentCustomer();
            Pageable pageable = PageRequest.of(0, 10);
            RecipeInteraction latest = row(croissant, RecipeInteractionType.BOOKMARK, null, now);
            RecipeInteraction older = row(croissant, RecipeInteractionType.BOOKMARK, null, now.minusSeconds(3600));
            when(repository.findByCustomer_IdAndInteractionTypeOrderByOccurredAtDesc(
                    customer.getId(), RecipeInteractionType.BOOKMARK, pageable))
                    .thenReturn(page(List.of(latest, older), pageable, 2));
            when(repository.findLatestIds(eq(customer.getId()), eq(Set.of(croissant.getId())), anyCollection()))
                    .thenReturn(Set.of(latest.getId()));
            when(bookmarkRepository.findRecipeIdsByCustomer(customer.getId(), Set.of(croissant.getId())))
                    .thenReturn(Set.of(croissant.getId()));
            when(ratingRepository.findRecipeIdsByCustomer(customer.getId(), Set.of(croissant.getId())))
                    .thenReturn(Set.of());

            PageResponse<RecipeInteractionResponse> result =
                    service.getCurrentCustomerHistory(RecipeInteractionType.BOOKMARK, pageable);

            assertThat(result.getContent()).extracting(RecipeInteractionResponse::getActive).containsExactly(true, false);
            verify(repository, never()).findByCustomer_IdOrderByOccurredAtDesc(any(), any());
        }

        // UTCID03
        @Test
        void getHistory_bookmarkRemovedAfterwards_shouldMarkLatestRowInactive() {
            givenCurrentCustomer();
            Pageable pageable = PageRequest.of(0, 10);
            RecipeInteraction latest = row(croissant, RecipeInteractionType.BOOKMARK, null, now);
            when(repository.findByCustomer_IdAndInteractionTypeOrderByOccurredAtDesc(
                    customer.getId(), RecipeInteractionType.BOOKMARK, pageable))
                    .thenReturn(page(List.of(latest), pageable, 1));
            when(repository.findLatestIds(eq(customer.getId()), anySet(), anyCollection())).thenReturn(Set.of(latest.getId()));
            when(bookmarkRepository.findRecipeIdsByCustomer(eq(customer.getId()), anySet())).thenReturn(Set.of());
            when(ratingRepository.findRecipeIdsByCustomer(eq(customer.getId()), anySet())).thenReturn(Set.of());

            PageResponse<RecipeInteractionResponse> result =
                    service.getCurrentCustomerHistory(RecipeInteractionType.BOOKMARK, pageable);

            assertThat(result.getContent()).extracting(RecipeInteractionResponse::getActive).containsExactly(false);
        }

        // UTCID04
        @Test
        void getHistory_mixedTypes_shouldCheckBookmarkAndRatingSeparately() {
            givenCurrentCustomer();
            Pageable pageable = PageRequest.of(0, 10);
            RecipeInteraction rating = row(croissant, RecipeInteractionType.RATING, 5, now);
            RecipeInteraction bookmark = row(brownie, RecipeInteractionType.BOOKMARK, null, now.minusSeconds(10));
            RecipeInteraction ratingOfBookmarkedOnly = row(brownie, RecipeInteractionType.RATING, 3, now.minusSeconds(20));
            RecipeInteraction view = row(brownie, RecipeInteractionType.VIEW, null, now.minusSeconds(30));
            when(repository.findByCustomer_IdOrderByOccurredAtDesc(customer.getId(), pageable))
                    .thenReturn(page(List.of(rating, bookmark, ratingOfBookmarkedOnly, view), pageable, 4));
            Set<UUID> recipeIds = Set.of(croissant.getId(), brownie.getId());
            when(repository.findLatestIds(eq(customer.getId()), eq(recipeIds), anyCollection()))
                    .thenReturn(Set.of(rating.getId(), bookmark.getId(), ratingOfBookmarkedOnly.getId()));
            when(bookmarkRepository.findRecipeIdsByCustomer(customer.getId(), recipeIds)).thenReturn(Set.of(brownie.getId()));
            when(ratingRepository.findRecipeIdsByCustomer(customer.getId(), recipeIds)).thenReturn(Set.of(croissant.getId()));

            PageResponse<RecipeInteractionResponse> result = service.getCurrentCustomerHistory(null, pageable);

            assertThat(result.getContent()).extracting(RecipeInteractionResponse::getActive)
                    .containsExactly(true, true, false, null);
            assertThat(result.getContent().get(0).getRatingScore()).isEqualTo(5);
        }

        // UTCID05
        @Test
        void getHistory_emptyPage_shouldReturnEmptyContentWithoutStateQueries() {
            givenCurrentCustomer();
            Pageable pageable = PageRequest.of(0, 10);
            when(repository.findByCustomer_IdAndInteractionTypeOrderByOccurredAtDesc(
                    customer.getId(), RecipeInteractionType.RATING, pageable))
                    .thenReturn(page(List.of(), pageable, 0));

            PageResponse<RecipeInteractionResponse> result =
                    service.getCurrentCustomerHistory(RecipeInteractionType.RATING, pageable);

            assertThat(result.getContent()).isEmpty();
            assertThat(result.getTotalElements()).isZero();
            assertThat(result.getTotalPages()).isZero();
            verifyNoInteractions(bookmarkRepository, ratingRepository);
        }

        // UTCID06
        @Test
        void getHistory_userWithoutCustomerProfile_shouldThrowCustomerNotFound() {
            authenticate();
            when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

            assertAppException(() -> service.getCurrentCustomerHistory(null, PageRequest.of(0, 10)),
                    RecipeInteractionErrorCode.CUSTOMER_NOT_FOUND);
            verifyNoInteractions(repository);
        }
    }
}
