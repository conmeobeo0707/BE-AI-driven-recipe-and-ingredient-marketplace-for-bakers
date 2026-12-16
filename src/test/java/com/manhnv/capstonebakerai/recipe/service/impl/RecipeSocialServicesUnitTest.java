package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.recipe.exception.RecipeBookmarkErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeRatingErrorCode;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeBookmarkRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeCommentRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeCommentUpdateRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRatingRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeBookmarkResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeCommentResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeRatingResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeBookmark;
import com.manhnv.capstonebakerai.recipe.entity.RecipeComment;
import com.manhnv.capstonebakerai.recipe.entity.RecipeRating;
import com.manhnv.capstonebakerai.recipe.enums.RecipeInteractionType;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.event.CommentCreatedEvent;
import com.manhnv.capstonebakerai.recipe.event.RatingCreatedEvent;
import com.manhnv.capstonebakerai.recipe.exception.RecipeCommentErrorCode;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeCommentMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeBookmarkRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeCommentRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRatingRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeInteractionService;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeSocialServicesUnitTest {

    private final RecipeCommentRepository commentRepository = mock(RecipeCommentRepository.class);
    private final RecipeRatingRepository ratingRepository = mock(RecipeRatingRepository.class);
    private final RecipeBookmarkRepository bookmarkRepository = mock(RecipeBookmarkRepository.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final RecipeInteractionService interactionService = mock(RecipeInteractionService.class);
    private final UserSummaryService userSummaryService = mock(UserSummaryService.class);

    private final RecipeCommentServiceImpl commentService = new RecipeCommentServiceImpl(commentRepository, recipeRepository, userRepository, publisher);
    private final RecipeRatingServiceImpl ratingService = new RecipeRatingServiceImpl(ratingRepository, recipeRepository, customerRepository, publisher, interactionService, userSummaryService);
    private final RecipeBookmarkServiceImpl bookmarkService = new RecipeBookmarkServiceImpl(bookmarkRepository, recipeRepository, customerRepository, interactionService);

    private final Pageable pageable = PageRequest.of(0, 10);
    private final User ownerA = User.builder().userId(UUID.randomUUID()).fullName("A").build();
    private final User userB = User.builder().userId(UUID.randomUUID()).fullName("B").build();
    private final User me = User.builder().userId(UUID.randomUUID()).fullName("Me").build();
    private final Customer customer = Customer.builder().id(UUID.randomUUID()).user(me).build();
    private final Customer otherCustomer = Customer.builder().id(UUID.randomUUID()).user(userB).build();
    private final Recipe recipeP = Recipe.builder().id(UUID.randomUUID()).title("Bánh flan").user(ownerA)
            .recipeStatus(RecipeStatus.PUBLISHED).build();
    private final Recipe recipeQ = Recipe.builder().id(UUID.randomUUID()).title("Bánh bò").user(ownerA)
            .recipeStatus(RecipeStatus.PUBLISHED).build();

    @BeforeEach
    void setUp() {
        TestAuth.login(me.getUserId(), "ROLE_CUSTOMER");
        when(recipeRepository.findById(recipeP.getId())).thenReturn(Optional.of(recipeP));
        when(recipeRepository.findById(recipeQ.getId())).thenReturn(Optional.of(recipeQ));
        when(userRepository.findById(me.getUserId())).thenReturn(Optional.of(me));
        when(customerRepository.findByUser_UserId(me.getUserId())).thenReturn(Optional.of(customer));
        when(commentRepository.save(any())).thenAnswer(inv -> {
            RecipeComment comment = inv.getArgument(0);
            if (comment.getId() == null) comment.setId(UUID.randomUUID());
            return comment;
        });
        when(ratingRepository.saveAndFlush(any())).thenAnswer(inv -> {
            RecipeRating rating = inv.getArgument(0);
            if (rating.getId() == null) rating.setId(UUID.randomUUID());
            return rating;
        });
        when(bookmarkRepository.save(any())).thenAnswer(inv -> {
            RecipeBookmark bookmark = inv.getArgument(0);
            if (bookmark.getId() == null) bookmark.setId(UUID.randomUUID());
            return bookmark;
        });
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    @Test
    void Interactions_NonPublishedRecipe_AreRejected() {
        for (RecipeStatus status : List.of(RecipeStatus.DRAFT, RecipeStatus.HIDDEN, RecipeStatus.PERSONAL)) {
            recipeP.setRecipeStatus(status);
            assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("x").build()),
                    RecipeErrorCode.RECIPE_NOT_PUBLISHED);
            assertError(() -> bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).build()),
                    RecipeErrorCode.RECIPE_NOT_PUBLISHED);
            assertError(() -> ratingService.create(RecipeRatingRequest.builder().recipeId(recipeP.getId()).score(5).build()),
                    RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        }
        verify(commentRepository, never()).save(any());
        verify(bookmarkRepository, never()).save(any());
        verify(ratingRepository, never()).saveAndFlush(any());
    }

    private <T> Page<T> page(int count, int pageNumber, int size, long total, Function<Integer, T> factory) {
        List<T> content = new ArrayList<>();
        for (int i = 0; i < count; i++) content.add(factory.apply(i));
        return new PageImpl<>(content, PageRequest.of(pageNumber, size), total);
    }

    private Page<RecipeComment> comments(int count) {
        return page(count, 0, 10, count, i -> RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).content("c" + i).build());
    }

    private Page<RecipeRating> ratings(int count) {
        return page(count, 0, 10, count, i -> RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).score(5).build());
    }

    private void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(errorCode));
    }

    private RecipeCommentRepository.ReplyCount replyCount(UUID parentId, long total) {
        return new RecipeCommentRepository.ReplyCount() {
            @Override
            public UUID getParentId() {
                return parentId;
            }

            @Override
            public long getTotal() {
                return total;
            }
        };
    }

    // getAll without a status filter is the staff comment-management view.
    @Test
    void GetAllRecipeComments_UTCID01() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(commentRepository.findByDeletedFalse(any(Pageable.class))).thenReturn(comments(3));
        assertThat(commentService.getAll(null, pageable).getContent()).hasSize(3);
    }

    @Test
    void GetAllRecipeComments_UTCID02() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(commentRepository.findByDeletedFalseAndContentContainingIgnoreCase(eq("NGON"), any())).thenReturn(comments(1));
        assertThat(commentService.getAll("NGON", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetAllRecipeComments_UTCID03() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(commentRepository.findByDeletedFalse(any(Pageable.class))).thenReturn(comments(3));
        assertThat(commentService.getAll("  ", pageable).getContent()).hasSize(3);
        verify(commentRepository, never()).findByDeletedFalseAndContentContainingIgnoreCase(any(), any());
    }

    @Test
    void ReadComments_CustomerAndGuest_OnlyPublishedRecipes() {
        when(commentRepository.findByDeletedFalseAndRecipe_RecipeStatus(eq(RecipeStatus.PUBLISHED), any())).thenReturn(comments(2));
        assertThat(commentService.getAll(null, pageable).getContent()).hasSize(2);
        verify(commentRepository, never()).findByDeletedFalse(any());

        when(commentRepository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(eq(ownerA.getUserId()), eq(RecipeStatus.PUBLISHED), any()))
                .thenReturn(comments(1));
        assertThat(commentService.getByUserId(ownerA.getUserId(), null, pageable).getContent()).hasSize(1);

        RecipeComment comment = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).content("c").build();
        when(commentRepository.findById(comment.getId())).thenReturn(Optional.of(comment));
        for (RecipeStatus status : List.of(RecipeStatus.DRAFT, RecipeStatus.HIDDEN, RecipeStatus.PERSONAL)) {
            recipeP.setRecipeStatus(status);
            for (boolean guest : List.of(false, true)) {
                if (guest) TestAuth.anonymous(); else TestAuth.login(me.getUserId(), "ROLE_CUSTOMER");
                assertError(() -> commentService.getByRecipeId(recipeP.getId(), null, pageable), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertError(() -> commentService.getById(comment.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertError(() -> commentService.getReplies(comment.getId(), null, pageable), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
            }
        }
        verify(commentRepository, never()).findVisibleRootsByRecipeId(any(), any());

        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        when(commentRepository.findVisibleRootsByRecipeId(eq(recipeP.getId()), any())).thenReturn(comments(1));
        assertThat(commentService.getByRecipeId(recipeP.getId(), null, pageable).getContent()).hasSize(1);
    }

    @Test
    void GetAllRecipeComments_UTCID04() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(commentRepository.findByDeletedFalseAndContentContainingIgnoreCase(eq("dở"), any())).thenReturn(comments(0));
        assertThat(commentService.getAll("dở", pageable).getContent()).isEmpty();
        verify(commentRepository, never()).countVisibleReplies(any());
    }

    @Test
    void GetRecipeCommentById_UTCID01() {
        RecipeComment c1 = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).user(userB).content("Ngon").build();
        when(commentRepository.findById(c1.getId())).thenReturn(Optional.of(c1));
        when(commentRepository.countVisibleReplies(List.of(c1.getId()))).thenReturn(List.of(replyCount(c1.getId(), 2)));
        RecipeCommentResponse response = commentService.getById(c1.getId());
        assertThat(response.getContent()).isEqualTo("Ngon");
        assertThat(response.getReplyCount()).isEqualTo(2);
        assertThat(response.isDeleted()).isFalse();
    }

    @Test
    void GetRecipeCommentById_UTCID02() {
        assertError(() -> commentService.getById(UUID.randomUUID()), RecipeCommentErrorCode.COMMENT_NOT_FOUND);
    }

    @Test
    void GetRecipeCommentById_UTCID03() {
        RecipeComment c1 = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).user(userB).content("Bí mật").deleted(true).build();
        when(commentRepository.findById(c1.getId())).thenReturn(Optional.of(c1));
        RecipeCommentResponse response = commentService.getById(c1.getId());
        assertThat(response.isDeleted()).isTrue();
        assertThat(response.getContent()).isEqualTo(RecipeCommentMapper.DELETED_CONTENT);
    }

    private CommentCreatedEvent publishedComment() {
        ArgumentCaptor<CommentCreatedEvent> event = ArgumentCaptor.forClass(CommentCreatedEvent.class);
        verify(publisher).publishEvent(event.capture());
        return event.getValue();
    }

    @Test
    void CreateRecipeComment_UTCID01() {
        RecipeCommentResponse response = commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("Ngon quá").build());
        assertThat(response.getContent()).isEqualTo("Ngon quá");
        assertThat(response.getUserId()).isEqualTo(me.getUserId());
        CommentCreatedEvent event = publishedComment();
        assertThat(event.parentCommentOwnerId()).isNull();
        assertThat(event.recipeOwnerId()).isEqualTo(ownerA.getUserId());
    }

    @Test
    void CreateRecipeComment_UTCID02() {
        RecipeComment parent = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).user(userB).content("Hỏi").build();
        when(commentRepository.findById(parent.getId())).thenReturn(Optional.of(parent));
        RecipeCommentResponse response = commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId())
                .content("Cảm ơn").parentId(parent.getId()).build());
        assertThat(response.getParentId()).isEqualTo(parent.getId());
        assertThat(publishedComment().parentCommentOwnerId()).isEqualTo(userB.getUserId());
    }

    @Test
    void CreateRecipeComment_UTCID03() {
        RecipeCommentResponse response = commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("  Ngon  ").build());
        assertThat(response.getContent()).isEqualTo("Ngon");
        assertThat(publishedComment().parentCommentOwnerId()).isNull();
    }

    @Test
    void CreateRecipeComment_UTCID04() {
        assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(UUID.randomUUID()).content("x").build()),
                RecipeCommentErrorCode.RECIPE_NOT_FOUND);
        verify(commentRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void CreateRecipeComment_UTCID05() {
        TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER");
        assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("x").build()),
                RecipeCommentErrorCode.USER_NOT_FOUND);
        verify(commentRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void CreateRecipeComment_UTCID06() {
        assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("x")
                .parentId(UUID.randomUUID()).build()), RecipeCommentErrorCode.PARENT_COMMENT_NOT_FOUND);
        verify(commentRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void CreateRecipeComment_UTCID07() {
        TestAuth.anonymous();
        assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("x").build()),
                CommonErrorCode.UNAUTHENTICATED);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void CreateRecipeComment_UTCID08() {
        RecipeComment parent = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeQ).user(userB).content("Hỏi").build();
        when(commentRepository.findById(parent.getId())).thenReturn(Optional.of(parent));
        assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("x")
                .parentId(parent.getId()).build()), RecipeCommentErrorCode.PARENT_RECIPE_MISMATCH);
        verify(commentRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void CreateRecipeComment_UTCID09() {
        RecipeComment parent = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).user(userB).content("Hỏi").deleted(true).build();
        when(commentRepository.findById(parent.getId())).thenReturn(Optional.of(parent));
        assertError(() -> commentService.create(RecipeCommentRequest.builder().recipeId(recipeP.getId()).content("x")
                .parentId(parent.getId()).build()), RecipeCommentErrorCode.COMMENT_ALREADY_DELETED);
        verify(commentRepository, never()).save(any());
    }

    private RecipeComment c1;
    private RecipeComment c2;

    private void stubComments(boolean c1HasParent) {
        c2 = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).user(userB).content("C2").build();
        c1 = RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).user(me).content("C1").parent(c1HasParent ? c2 : null).build();
        when(commentRepository.findById(c1.getId())).thenReturn(Optional.of(c1));
        when(commentRepository.findById(c2.getId())).thenReturn(Optional.of(c2));
    }

    private RecipeCommentUpdateRequest updateRequest(String content) {
        return RecipeCommentUpdateRequest.builder().content(content).build();
    }

    @Test
    void UpdateRecipeComment_UTCID01() {
        stubComments(false);
        RecipeCommentResponse response = commentService.update(c1.getId(), updateRequest(" Sửa "));
        assertThat(response.getContent()).isEqualTo("Sửa");
        assertThat(response.getUserId()).isEqualTo(me.getUserId());
        assertThat(response.getRecipeId()).isEqualTo(recipeP.getId());
    }

    @Test
    void UpdateRecipeComment_UTCID02() {
        stubComments(true);
        RecipeCommentResponse response = commentService.update(c1.getId(), updateRequest("Trả lời"));
        assertThat(response.getParentId()).isEqualTo(c2.getId());
    }

    @Test
    void UpdateRecipeComment_UTCID03() {
        stubComments(false);
        assertError(() -> commentService.update(c2.getId(), updateRequest("Hack")), RecipeCommentErrorCode.COMMENT_ACCESS_DENIED);
        assertThat(c2.getContent()).isEqualTo("C2");
        verify(commentRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeComment_UTCID04() {
        stubComments(false);
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        RecipeCommentResponse response = commentService.update(c2.getId(), updateRequest("Đã kiểm duyệt"));
        assertThat(response.getContent()).isEqualTo("Đã kiểm duyệt");
        assertThat(response.getUserId()).isEqualTo(userB.getUserId());
    }

    @Test
    void UpdateRecipeComment_UTCID05() {
        assertError(() -> commentService.update(UUID.randomUUID(), updateRequest("x")), RecipeCommentErrorCode.COMMENT_NOT_FOUND);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeComment_UTCID06() {
        stubComments(false);
        c1.setDeleted(true);
        assertError(() -> commentService.update(c1.getId(), updateRequest("x")), RecipeCommentErrorCode.COMMENT_ALREADY_DELETED);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void DeleteRecipeComment_UTCID01() {
        stubComments(false);
        commentService.delete(c1.getId());
        assertThat(c1.isDeleted()).isTrue();
        verify(commentRepository).save(c1);
        verify(commentRepository, never()).deleteById(any());
        verify(commentRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeComment_UTCID02() {
        assertError(() -> commentService.delete(UUID.randomUUID()), RecipeCommentErrorCode.COMMENT_NOT_FOUND);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void DeleteRecipeComment_UTCID03() {
        stubComments(false);
        assertError(() -> commentService.delete(c2.getId()), RecipeCommentErrorCode.COMMENT_ACCESS_DENIED);
        assertThat(c2.isDeleted()).isFalse();
        verify(commentRepository, never()).save(any());
    }

    @Test
    void DeleteRecipeComment_UTCID04() {
        stubComments(false);
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        commentService.delete(c2.getId());
        assertThat(c2.isDeleted()).isTrue();
        assertThat(c2.getUser()).isEqualTo(userB);
    }

    @Test
    void DeleteRecipeComment_UTCID05() {
        stubComments(false);
        c1.setDeleted(true);
        assertError(() -> commentService.delete(c1.getId()), RecipeCommentErrorCode.COMMENT_ALREADY_DELETED);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void GetCommentsByRecipeId_UTCID01() {
        Page<RecipeComment> roots = comments(2);
        UUID first = roots.getContent().get(0).getId();
        when(commentRepository.findVisibleRootsByRecipeId(eq(recipeP.getId()), any(Pageable.class))).thenReturn(roots);
        when(commentRepository.countVisibleReplies(any())).thenReturn(List.of(replyCount(first, 3)));
        PageResponse<RecipeCommentResponse> response = commentService.getByRecipeId(recipeP.getId(), null, pageable);
        assertThat(response.getContent()).hasSize(2);
        assertThat(response.getContent().get(0).getReplyCount()).isEqualTo(3);
        assertThat(response.getContent().get(1).getReplyCount()).isZero();
        verify(commentRepository).countVisibleReplies(any());
    }

    @Test
    void GetCommentsByRecipeId_UTCID02() {
        when(commentRepository.searchRootsByRecipeId(eq(recipeP.getId()), eq("MỀM"), any())).thenReturn(comments(1));
        assertThat(commentService.getByRecipeId(recipeP.getId(), "MỀM", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetCommentsByRecipeId_UTCID03() {
        when(commentRepository.findVisibleRootsByRecipeId(eq(recipeP.getId()), any(Pageable.class))).thenReturn(comments(2));
        assertThat(commentService.getByRecipeId(recipeP.getId(), "", pageable).getContent()).hasSize(2);
        verify(commentRepository, never()).searchRootsByRecipeId(any(), any(), any());
    }

    @Test
    void GetCommentsByRecipeId_UTCID04() {
        when(commentRepository.findVisibleRootsByRecipeId(eq(recipeQ.getId()), any(Pageable.class))).thenReturn(comments(0));
        assertThat(commentService.getByRecipeId(recipeQ.getId(), null, pageable).getContent()).isEmpty();
    }

    @Test
    void GetCommentsByRecipeId_UTCID05() {
        Page<RecipeComment> firstPage = page(10, 0, 10, 25, i -> RecipeComment.builder().id(UUID.randomUUID()).recipe(recipeP).content("c" + i).build());
        when(commentRepository.findVisibleRootsByRecipeId(eq(recipeP.getId()), any(Pageable.class))).thenReturn(firstPage);
        PageResponse<RecipeCommentResponse> response = commentService.getByRecipeId(recipeP.getId(), null, pageable);
        assertThat(response.getSize()).isEqualTo(10);
        assertThat(response.isHasNext()).isTrue();
        assertThat(response.getTotalPages()).isEqualTo(3);
    }

    @Test
    void GetCommentReplies_UTCID01() {
        UUID parent = UUID.randomUUID();
        when(commentRepository.findVisibleRepliesByParentId(eq(parent), any())).thenReturn(comments(2));
        assertThat(commentService.getReplies(parent, null, pageable).getContent()).hasSize(2);
    }

    @Test
    void GetCommentReplies_UTCID02() {
        UUID parent = UUID.randomUUID();
        when(commentRepository.searchRepliesByParentId(eq(parent), eq("Cảm Ơn"), any())).thenReturn(comments(1));
        assertThat(commentService.getReplies(parent, "Cảm Ơn", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetCommentReplies_UTCID03() {
        UUID parent = UUID.randomUUID();
        when(commentRepository.findVisibleRepliesByParentId(eq(parent), any())).thenReturn(comments(2));
        assertThat(commentService.getReplies(parent, " ", pageable).getContent()).hasSize(2);
    }

    @Test
    void GetCommentReplies_UTCID04() {
        UUID parent = UUID.randomUUID();
        when(commentRepository.findVisibleRepliesByParentId(eq(parent), any())).thenReturn(comments(0));
        PageResponse<RecipeCommentResponse> response = commentService.getReplies(parent, null, pageable);
        assertThat(response.getContent()).isEmpty();
        assertThat(response.isHasNext()).isFalse();
    }

    @Test
    void GetAllRecipeRatings_UTCID01() {
        when(ratingRepository.findAll(any(Pageable.class))).thenReturn(ratings(3));
        assertThat(ratingService.getAll(null, pageable).getContent()).hasSize(3);
    }

    @Test
    void GetAllRecipeRatings_UTCID02() {
        when(ratingRepository.findByScore(eq(5), any())).thenReturn(ratings(2));
        assertThat(ratingService.getAll("5", pageable).getContent()).hasSize(2);
    }

    @Test
    void GetAllRecipeRatings_UTCID03() {
        when(ratingRepository.findByScore(eq(3), any())).thenReturn(ratings(1));
        assertThat(ratingService.getAll(" 3 ", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetAllRecipeRatings_UTCID04() {
        when(ratingRepository.findAll(any(Pageable.class))).thenReturn(ratings(3));
        assertThat(ratingService.getAll("abc", pageable).getContent()).hasSize(3);
        verify(ratingRepository, never()).findByScore(anyInt(), any());
    }

    @Test
    void GetAllRecipeRatings_UTCID05() {
        when(ratingRepository.findByScore(eq(4), any())).thenReturn(ratings(0));
        assertThat(ratingService.getAll("4", pageable).getContent()).isEmpty();
    }

    @Test
    void GetRecipeRatingById_UTCID01() {
        RecipeRating r1 = RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).score(4).build();
        when(ratingRepository.findById(r1.getId())).thenReturn(Optional.of(r1));
        assertThat(ratingService.getById(r1.getId()).getScore()).isEqualTo(4);
    }

    @Test
    void GetRatingsByRecipeId_IncludesRaterSummary() {
        RecipeRating mine = RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).score(4).build();
        RecipeRating other = RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).customer(otherCustomer).score(5).build();
        when(ratingRepository.findByRecipe_Id(eq(recipeP.getId()), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(mine, other), pageable, 2));
        UserSummaryResponse meSummary = new UserSummaryResponse(me.getUserId(), "Me", "https://img/me.png");
        when(userSummaryService.getSummaries(java.util.Set.of(me.getUserId(), userB.getUserId())))
                .thenReturn(java.util.Map.of(me.getUserId(), meSummary));

        List<RecipeRatingResponse> content = ratingService.getByRecipeId(recipeP.getId(), null, pageable).getContent();

        assertThat(content.get(0).getCustomerId()).isEqualTo(customer.getId());
        assertThat(content.get(0).getUserId()).isEqualTo(me.getUserId());
        assertThat(content.get(0).getUser()).isEqualTo(meSummary);
        assertThat(content.get(1).getUserId()).isEqualTo(userB.getUserId());
        assertThat(content.get(1).getUser()).isNull();
        verify(userSummaryService).getSummaries(any());
    }

    @Test
    void GetRecipeRatingById_UTCID02() {
        assertThatThrownBy(() -> ratingService.getById(UUID.randomUUID())).hasMessage("RecipeRating not found");
    }

    private RecipeRatingResponse rate(Integer score, String recommId, String average) {
        when(ratingRepository.findAverageRatingByRecipeId(recipeP.getId())).thenReturn(average == null ? null : new BigDecimal(average));
        return ratingService.create(RecipeRatingRequest.builder().recipeId(recipeP.getId()).score(score).recommId(recommId).build());
    }

    private void assertRated(int score, String recommId, String average) {
        assertThat(recipeP.getAverageRating()).isEqualByComparingTo(average);
        verify(recipeRepository).incrementRatingCount(recipeP.getId());
        verify(interactionService).record(customer.getId(), recipeP.getId(), RecipeInteractionType.RATING, score, recommId);
        ArgumentCaptor<RatingCreatedEvent> event = ArgumentCaptor.forClass(RatingCreatedEvent.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue().score()).isEqualTo(score);
    }

    private void assertNotRated() {
        verify(ratingRepository, never()).saveAndFlush(any());
        verify(recipeRepository, never()).incrementRatingCount(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void CreateRecipeRating_UTCID01() {
        assertThat(rate(4, null, "4").getScore()).isEqualTo(4);
        assertRated(4, null, "4");
    }

    @Test
    void CreateRecipeRating_UTCID02() {
        assertThat(rate(1, null, "2.5").getScore()).isEqualTo(1);
        assertRated(1, null, "2.5");
    }

    @Test
    void CreateRecipeRating_UTCID03() {
        assertThat(rate(5, null, "4.5").getScore()).isEqualTo(5);
        assertRated(5, null, "4.5");
    }

    @Test
    void CreateRecipeRating_UTCID04() {
        assertThat(rate(3, "rec-123", "3.5").getScore()).isEqualTo(3);
        assertRated(3, "rec-123", "3.5");
    }

    @Test
    void CreateRecipeRating_UTCID05() {
        assertThatThrownBy(() -> rate(0, null, null)).hasMessage("Rating score must be from 1 to 5");
        assertNotRated();
    }

    @Test
    void CreateRecipeRating_UTCID06() {
        assertThatThrownBy(() -> rate(6, null, null)).hasMessage("Rating score must be from 1 to 5");
        assertNotRated();
    }

    @Test
    void CreateRecipeRating_UTCID07() {
        assertThatThrownBy(() -> ratingService.create(RecipeRatingRequest.builder().recipeId(UUID.randomUUID()).score(3).build()))
                .hasMessage("Recipe not found");
        assertNotRated();
    }

    @Test
    void CreateRecipeRating_UTCID08() {
        when(customerRepository.findByUser_UserId(me.getUserId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> rate(3, null, null)).hasMessage("Customer not found");
        assertNotRated();
    }

    @Test
    void CreateRecipeRating_UTCID09() {
        when(ratingRepository.existsByRecipe_IdAndCustomer_Id(recipeP.getId(), customer.getId())).thenReturn(true);
        assertThatThrownBy(() -> rate(3, null, null)).hasMessage("Rating already exists");
        assertError(() -> rate(3, null, null), RecipeRatingErrorCode.RATING_ALREADY_EXISTS);
        assertNotRated();
    }

    @Test
    void CreateRecipeRating_InvalidScore_ReturnsBadRequestCode() {
        assertError(() -> rate(6, null, null), RecipeRatingErrorCode.INVALID_RATING_SCORE);
        assertError(() -> rate(null, null, null), RecipeRatingErrorCode.RATING_SCORE_REQUIRED);
        assertNotRated();
    }

    @Test
    void CreateRecipeRating_UTCID10() {
        assertThatThrownBy(() -> rate(null, null, null)).hasMessage("Rating score is required");
        assertNotRated();
    }

    private RecipeRating r1;

    private void myRating() {
        r1 = RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).score(4).build();
        when(ratingRepository.findById(r1.getId())).thenReturn(Optional.of(r1));
    }

    private RecipeRatingResponse updateRating(UUID recipeId, Integer score) {
        return ratingService.update(r1.getId(), RecipeRatingRequest.builder().recipeId(recipeId).score(score).build());
    }

    @Test
    void UpdateRecipeRating_UTCID01() {
        myRating();
        when(ratingRepository.findAverageRatingByRecipeId(recipeP.getId())).thenReturn(new BigDecimal("2"));
        assertThat(updateRating(recipeP.getId(), 2).getScore()).isEqualTo(2);
        assertThat(recipeP.getAverageRating()).isEqualByComparingTo("2");
        verify(recipeRepository, never()).decrementRatingCount(any());
    }

    @Test
    void UpdateRecipeRating_UTCID02() {
        myRating();
        when(ratingRepository.findAverageRatingByRecipeId(recipeP.getId())).thenReturn(new BigDecimal("3"));
        when(ratingRepository.findAverageRatingByRecipeId(recipeQ.getId())).thenReturn(new BigDecimal("5"));
        assertThat(updateRating(recipeQ.getId(), 5).getRecipeId()).isEqualTo(recipeQ.getId());
        assertThat(recipeP.getAverageRating()).isEqualByComparingTo("3");
        assertThat(recipeQ.getAverageRating()).isEqualByComparingTo("5");
        verify(recipeRepository).decrementRatingCount(recipeP.getId());
        verify(recipeRepository).incrementRatingCount(recipeQ.getId());
        verify(interactionService).remove(customer.getId(), recipeP.getId(), RecipeInteractionType.RATING);
        verify(interactionService).record(eq(customer.getId()), eq(recipeQ.getId()), eq(RecipeInteractionType.RATING), eq(5), isNull());
    }

    @Test
    void UpdateRecipeRating_UTCID03() {
        myRating();
        when(ratingRepository.findAverageRatingByRecipeId(recipeP.getId())).thenReturn(BigDecimal.ONE);
        assertThat(updateRating(recipeP.getId(), 1).getScore()).isEqualTo(1);
        assertThat(recipeP.getAverageRating()).isEqualByComparingTo("1");
    }

    @Test
    void UpdateRecipeRating_UTCID04() {
        myRating();
        assertThatThrownBy(() -> updateRating(recipeP.getId(), 7)).hasMessage("Rating score must be from 1 to 5");
        assertThat(r1.getScore()).isEqualTo(4);
        verify(ratingRepository, never()).saveAndFlush(any());
    }

    @Test
    void UpdateRecipeRating_UTCID05() {
        assertThatThrownBy(() -> ratingService.update(UUID.randomUUID(), RecipeRatingRequest.builder().recipeId(recipeP.getId()).score(3).build()))
                .hasMessage("RecipeRating not found");
        verify(ratingRepository, never()).saveAndFlush(any());
    }

    @Test
    void UpdateRecipeRating_UTCID06() {
        RecipeRating others = RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).customer(otherCustomer).score(4).build();
        when(ratingRepository.findById(others.getId())).thenReturn(Optional.of(others));
        assertThatThrownBy(() -> ratingService.update(others.getId(), RecipeRatingRequest.builder().recipeId(recipeP.getId()).score(3).build()))
                .hasMessage("RecipeRating not found");
        verify(ratingRepository, never()).saveAndFlush(any());
    }

    @Test
    void UpdateRecipeRating_UTCID07() {
        myRating();
        when(ratingRepository.existsByRecipe_IdAndCustomer_Id(recipeQ.getId(), customer.getId())).thenReturn(true);
        assertThatThrownBy(() -> updateRating(recipeQ.getId(), 5)).hasMessage("Rating already exists");
        verify(ratingRepository, never()).saveAndFlush(any());
    }

    @Test
    void UpdateRecipeRating_UTCID08() {
        myRating();
        assertThatThrownBy(() -> updateRating(UUID.randomUUID(), 5)).hasMessage("Recipe not found");
        verify(ratingRepository, never()).saveAndFlush(any());
    }

    @Test
    void DeleteRecipeRating_UTCID01() {
        myRating();
        when(ratingRepository.findAverageRatingByRecipeId(recipeP.getId())).thenReturn(new BigDecimal("2"));
        ratingService.delete(r1.getId());
        verify(ratingRepository).delete(r1);
        assertThat(recipeP.getAverageRating()).isEqualByComparingTo("2");
        verify(recipeRepository).decrementRatingCount(recipeP.getId());
        verify(interactionService).remove(customer.getId(), recipeP.getId(), RecipeInteractionType.RATING);
    }

    @Test
    void DeleteRecipeRating_UTCID02() {
        myRating();
        when(ratingRepository.findAverageRatingByRecipeId(recipeP.getId())).thenReturn(null);
        ratingService.delete(r1.getId());
        verify(ratingRepository).delete(r1);
        assertThat(recipeP.getAverageRating()).isNull();
        verify(recipeRepository).decrementRatingCount(recipeP.getId());
    }

    @Test
    void DeleteRecipeRating_UTCID03() {
        assertThatThrownBy(() -> ratingService.delete(UUID.randomUUID())).hasMessage("RecipeRating not found");
        verify(ratingRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeRating_UTCID04() {
        RecipeRating others = RecipeRating.builder().id(UUID.randomUUID()).recipe(recipeP).customer(otherCustomer).score(4).build();
        when(ratingRepository.findById(others.getId())).thenReturn(Optional.of(others));
        assertThatThrownBy(() -> ratingService.delete(others.getId())).hasMessage("RecipeRating not found");
        verify(ratingRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeRating_UTCID05() {
        myRating();
        when(customerRepository.findByUser_UserId(me.getUserId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> ratingService.delete(r1.getId())).hasMessage("Customer not found");
        verify(ratingRepository, never()).delete(any());
    }

    @Test
    void GetRatingsByRecipeId_UTCID01() {
        when(ratingRepository.findByRecipe_Id(eq(recipeP.getId()), any(Pageable.class))).thenReturn(ratings(3));
        assertThat(ratingService.getByRecipeId(recipeP.getId(), null, pageable).getContent()).hasSize(3);
    }

    @Test
    void GetRatingsByRecipeId_UTCID02() {
        when(ratingRepository.findByRecipe_IdAndScore(eq(recipeP.getId()), eq(4), any())).thenReturn(ratings(2));
        assertThat(ratingService.getByRecipeId(recipeP.getId(), "4", pageable).getContent()).hasSize(2);
    }

    @Test
    void GetRatingsByRecipeId_UTCID03() {
        when(ratingRepository.findByRecipe_Id(eq(recipeP.getId()), any(Pageable.class))).thenReturn(ratings(3));
        assertThat(ratingService.getByRecipeId(recipeP.getId(), "bốn", pageable).getContent()).hasSize(3);
    }

    @Test
    void GetRatingsByRecipeId_UTCID04() {
        when(ratingRepository.findByRecipe_Id(eq(recipeQ.getId()), any(Pageable.class))).thenReturn(ratings(0));
        assertThat(ratingService.getByRecipeId(recipeQ.getId(), null, pageable).getContent()).isEmpty();
    }

    @Test
    void GetRecipeBookmarkById_UTCID01() {
        RecipeBookmark b1 = RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).build();
        when(bookmarkRepository.findById(b1.getId())).thenReturn(Optional.of(b1));
        assertThat(bookmarkService.getById(b1.getId()).getRecipeId()).isEqualTo(recipeP.getId());
    }

    @Test
    void GetRecipeBookmarkById_UTCID02() {
        assertThatThrownBy(() -> bookmarkService.getById(UUID.randomUUID())).hasMessage("RecipeBookmark not found");
    }

    private void assertNotBookmarked() {
        verify(bookmarkRepository, never()).save(any());
        verify(recipeRepository, never()).incrementBookmarkCount(any());
    }

    @Test
    void CreateRecipeBookmark_UTCID01() {
        RecipeBookmarkResponse response = bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).build());
        assertThat(response.getRecipeId()).isEqualTo(recipeP.getId());
        verify(recipeRepository).incrementBookmarkCount(recipeP.getId());
        verify(interactionService).record(eq(customer.getId()), eq(recipeP.getId()), eq(RecipeInteractionType.BOOKMARK), isNull(), isNull());
    }

    @Test
    void CreateRecipeBookmark_UTCID02() {
        bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).recommId("rec-001").build());
        verify(recipeRepository).incrementBookmarkCount(recipeP.getId());
        verify(interactionService).record(eq(customer.getId()), eq(recipeP.getId()), eq(RecipeInteractionType.BOOKMARK), isNull(), eq("rec-001"));
    }

    @Test
    void CreateRecipeBookmark_UTCID03() {
        assertThatThrownBy(() -> bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(UUID.randomUUID()).build()))
                .hasMessage("Recipe not found");
        assertNotBookmarked();
    }

    @Test
    void CreateRecipeBookmark_UTCID04() {
        when(customerRepository.findByUser_UserId(me.getUserId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).build()))
                .hasMessage("Customer not found");
        assertNotBookmarked();
    }

    @Test
    void CreateRecipeBookmark_UTCID05() {
        when(bookmarkRepository.existsByRecipe_IdAndCustomer_Id(recipeP.getId(), customer.getId())).thenReturn(true);
        assertThatThrownBy(() -> bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).build()))
                .hasMessage("Bookmark already exists");
        assertError(() -> bookmarkService.create(RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).build()),
                RecipeBookmarkErrorCode.BOOKMARK_ALREADY_EXISTS);
        assertNotBookmarked();
    }

    private RecipeBookmark b1;

    private void myBookmark() {
        b1 = RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).build();
        when(bookmarkRepository.findById(b1.getId())).thenReturn(Optional.of(b1));
    }

    @Test
    void UpdateRecipeBookmark_UTCID01() {
        myBookmark();
        assertThat(bookmarkService.update(b1.getId(), RecipeBookmarkRequest.builder().recipeId(recipeQ.getId()).build()).getRecipeId())
                .isEqualTo(recipeQ.getId());
        verify(recipeRepository).decrementBookmarkCount(recipeP.getId());
        verify(recipeRepository).incrementBookmarkCount(recipeQ.getId());
        verify(interactionService).remove(customer.getId(), recipeP.getId(), RecipeInteractionType.BOOKMARK);
    }

    @Test
    void UpdateRecipeBookmark_UTCID02() {
        myBookmark();
        assertThat(bookmarkService.update(b1.getId(), RecipeBookmarkRequest.builder().recipeId(recipeP.getId()).build()).getRecipeId())
                .isEqualTo(recipeP.getId());
        verify(recipeRepository, never()).decrementBookmarkCount(any());
        verify(recipeRepository, never()).incrementBookmarkCount(any());
        verify(interactionService, never()).remove(any(), any(), any());
    }

    @Test
    void UpdateRecipeBookmark_UTCID03() {
        assertThatThrownBy(() -> bookmarkService.update(UUID.randomUUID(), RecipeBookmarkRequest.builder().recipeId(recipeQ.getId()).build()))
                .hasMessage("RecipeBookmark not found");
        verify(bookmarkRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeBookmark_UTCID04() {
        RecipeBookmark others = RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(otherCustomer).build();
        when(bookmarkRepository.findById(others.getId())).thenReturn(Optional.of(others));
        assertThatThrownBy(() -> bookmarkService.update(others.getId(), RecipeBookmarkRequest.builder().recipeId(recipeQ.getId()).build()))
                .hasMessage("RecipeBookmark not found");
        verify(bookmarkRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeBookmark_UTCID05() {
        myBookmark();
        when(bookmarkRepository.existsByRecipe_IdAndCustomer_Id(recipeQ.getId(), customer.getId())).thenReturn(true);
        assertThatThrownBy(() -> bookmarkService.update(b1.getId(), RecipeBookmarkRequest.builder().recipeId(recipeQ.getId()).build()))
                .hasMessage("Bookmark already exists");
        verify(bookmarkRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeBookmark_UTCID06() {
        myBookmark();
        assertThatThrownBy(() -> bookmarkService.update(b1.getId(), RecipeBookmarkRequest.builder().recipeId(UUID.randomUUID()).build()))
                .hasMessage("Recipe not found");
        verify(bookmarkRepository, never()).save(any());
    }

    @Test
    void DeleteRecipeBookmark_UTCID01() {
        myBookmark();
        bookmarkService.delete(b1.getId());
        verify(bookmarkRepository).delete(b1);
        verify(recipeRepository).decrementBookmarkCount(recipeP.getId());
        verify(interactionService).remove(customer.getId(), recipeP.getId(), RecipeInteractionType.BOOKMARK);
    }

    @Test
    void DeleteRecipeBookmark_UTCID02() {
        assertThatThrownBy(() -> bookmarkService.delete(UUID.randomUUID())).hasMessage("RecipeBookmark not found");
        verify(bookmarkRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeBookmark_UTCID03() {
        RecipeBookmark others = RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(otherCustomer).build();
        when(bookmarkRepository.findById(others.getId())).thenReturn(Optional.of(others));
        assertThatThrownBy(() -> bookmarkService.delete(others.getId())).hasMessage("RecipeBookmark not found");
        verify(bookmarkRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeBookmark_UTCID04() {
        myBookmark();
        when(customerRepository.findByUser_UserId(me.getUserId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookmarkService.delete(b1.getId())).hasMessage("Customer not found");
        verify(bookmarkRepository, never()).delete(any());
    }

    @Test
    void GetBookmarksByCustomerId_UTCID01() {
        when(bookmarkRepository.findByCustomer_IdAndRecipe_RecipeStatus(eq(customer.getId()), eq(RecipeStatus.PUBLISHED), any())).thenReturn(page(3, 0, 10, 3,
                i -> RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).build()));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getByCustomerId(customer.getId(), pageable);
        assertThat(result.getContent()).hasSize(3);
        assertThat(result.getTotalPages()).isEqualTo(1);
    }

    @Test
    void GetBookmarksByCustomerId_UTCID02() {
        when(bookmarkRepository.findByCustomer_IdAndRecipe_RecipeStatus(eq(customer.getId()), eq(RecipeStatus.PUBLISHED), any())).thenReturn(page(1, 1, 2, 3,
                i -> RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).build()));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getByCustomerId(customer.getId(), PageRequest.of(1, 2));
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getCurrentPage()).isEqualTo(1);
        assertThat(result.getTotalPages()).isEqualTo(2);
    }

    @Test
    void GetBookmarksByCustomerId_UTCID03() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        UUID none = UUID.randomUUID();
        when(bookmarkRepository.findByCustomer_IdAndRecipe_RecipeStatus(eq(none), eq(RecipeStatus.PUBLISHED), any())).thenReturn(page(0, 0, 10, 0,
                i -> RecipeBookmark.builder().build()));
        assertThat(bookmarkService.getByCustomerId(none, pageable).getContent()).isEmpty();
    }

    @Test
    void GetBookmarksByCustomerId_UTCID04() {
        assertThatThrownBy(() -> bookmarkService.getByCustomerId(otherCustomer.getId(), pageable))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(bookmarkRepository, never()).findByCustomer_IdAndRecipe_RecipeStatus(eq(otherCustomer.getId()), any(), any());
    }

    @Test
    void GetBookmarksByCustomerId_OnlyPublishedRecipes() {
        when(bookmarkRepository.findByCustomer_IdAndRecipe_RecipeStatus(eq(customer.getId()), eq(RecipeStatus.PUBLISHED), any()))
                .thenReturn(page(1, 0, 10, 1,
                        i -> RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).build()));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getByCustomerId(customer.getId(), pageable);
        assertThat(result.getContent()).extracting(RecipeBookmarkResponse::getRecipeId).containsExactly(recipeP.getId());
        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(bookmarkRepository, never()).findByCustomer_Id(any(), any());
    }

    private Page<RecipeBookmark> bookmarks(int count, int pageNumber, int size, long total) {
        return page(count, pageNumber, size, total,
                i -> RecipeBookmark.builder().id(UUID.randomUUID()).recipe(recipeP).customer(customer).build());
    }

    @Test
    void GetAllRecipeBookmarks_UTCID01() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        when(bookmarkRepository.findAll(any(Pageable.class))).thenReturn(bookmarks(3, 0, 10, 3));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getAll(pageable);
        assertThat(result.getContent()).hasSize(3);
        verify(bookmarkRepository, never()).findByCustomer_Id(any(), any());
    }

    @Test
    void GetAllRecipeBookmarks_UTCID02() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(bookmarkRepository.findAll(any(Pageable.class))).thenReturn(bookmarks(1, 1, 2, 3));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getAll(PageRequest.of(1, 2));
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getCurrentPage()).isEqualTo(1);
        assertThat(result.getTotalPages()).isEqualTo(2);
    }

    @Test
    void GetAllRecipeBookmarks_UTCID03() {
        when(bookmarkRepository.findByCustomer_Id(eq(customer.getId()), any())).thenReturn(bookmarks(2, 0, 10, 2));
        assertThat(bookmarkService.getAll(pageable).getContent()).hasSize(2);
        verify(bookmarkRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void GetAllRecipeBookmarks_UTCID04() {
        when(customerRepository.findByUser_UserId(me.getUserId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookmarkService.getAll(pageable))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(bookmarkRepository, never()).findByCustomer_Id(any(), any());
        verify(bookmarkRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void GetAllRecipeBookmarks_UTCID05() {
        when(bookmarkRepository.findByCustomer_Id(eq(customer.getId()), any())).thenReturn(bookmarks(0, 0, 10, 0));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getAll(pageable);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.isHasNext()).isFalse();
    }

    @Test
    void GetBookmarksByRecipeId_UTCID01() {
        when(bookmarkRepository.findByRecipe_Id(eq(recipeP.getId()), any())).thenReturn(bookmarks(2, 0, 10, 2));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getByRecipeId(recipeP.getId(), pageable);
        assertThat(result.getContent()).hasSize(2)
                .allSatisfy(b -> assertThat(b.getRecipeId()).isEqualTo(recipeP.getId()));
    }

    @Test
    void GetBookmarksByRecipeId_UTCID02() {
        when(bookmarkRepository.findByRecipe_Id(eq(recipeP.getId()), any())).thenReturn(bookmarks(2, 1, 2, 5));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getByRecipeId(recipeP.getId(), PageRequest.of(1, 2));
        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getCurrentPage()).isEqualTo(1);
        assertThat(result.getTotalPages()).isEqualTo(3);
        assertThat(result.isHasNext()).isTrue();
    }

    @Test
    void GetBookmarksByRecipeId_UTCID03() {
        when(bookmarkRepository.findByRecipe_Id(eq(recipeQ.getId()), any())).thenReturn(bookmarks(0, 0, 10, 0));
        PageResponse<RecipeBookmarkResponse> result = bookmarkService.getByRecipeId(recipeQ.getId(), pageable);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.isHasNext()).isFalse();
    }

    @Test
    void GetRatingsByCustomerId_UTCID01() {
        when(ratingRepository.findByCustomer_Id(eq(customer.getId()), any())).thenReturn(ratings(3));
        assertThat(ratingService.getByCustomerId(customer.getId(), null, pageable).getContent()).hasSize(3);
    }

    @Test
    void GetRatingsByCustomerId_UTCID02() {
        when(ratingRepository.findByCustomer_IdAndScore(eq(customer.getId()), eq(5), any())).thenReturn(ratings(2));
        assertThat(ratingService.getByCustomerId(customer.getId(), "5", pageable).getContent()).hasSize(2);
        verify(ratingRepository, never()).findByCustomer_Id(any(), any());
    }

    @Test
    void GetRatingsByCustomerId_UTCID03() {
        when(ratingRepository.findByCustomer_IdAndScore(eq(customer.getId()), eq(4), any())).thenReturn(ratings(1));
        assertThat(ratingService.getByCustomerId(customer.getId(), " 4 ", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetRatingsByCustomerId_UTCID04() {
        when(ratingRepository.findByCustomer_Id(eq(customer.getId()), any())).thenReturn(ratings(3));
        assertThat(ratingService.getByCustomerId(customer.getId(), "abc", pageable).getContent()).hasSize(3);
        verify(ratingRepository, never()).findByCustomer_IdAndScore(any(), anyInt(), any());
    }

    @Test
    void GetRatingsByCustomerId_UTCID05() {
        when(ratingRepository.findByCustomer_Id(eq(otherCustomer.getId()), any())).thenReturn(ratings(0));
        assertThat(ratingService.getByCustomerId(otherCustomer.getId(), null, pageable).getContent()).isEmpty();
    }

    @Test
    void GetCommentsByUserId_UTCID01() {
        when(commentRepository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(eq(ownerA.getUserId()), eq(RecipeStatus.PUBLISHED), any()))
                .thenReturn(comments(2));
        assertThat(commentService.getByUserId(ownerA.getUserId(), null, pageable).getContent()).hasSize(2);
        verify(commentRepository, never()).findByUser_UserIdAndDeletedFalse(any(), any());
    }

    @Test
    void GetCommentsByUserId_UTCID02() {
        when(commentRepository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatusAndContentContainingIgnoreCase(
                eq(ownerA.getUserId()), eq(RecipeStatus.PUBLISHED), eq("ngon"), any())).thenReturn(comments(1));
        assertThat(commentService.getByUserId(ownerA.getUserId(), " ngon ", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetCommentsByUserId_UTCID03() {
        when(commentRepository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(eq(ownerA.getUserId()), eq(RecipeStatus.PUBLISHED), any()))
                .thenReturn(comments(2));
        assertThat(commentService.getByUserId(ownerA.getUserId(), "   ", pageable).getContent()).hasSize(2);
        verify(commentRepository, never()).findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatusAndContentContainingIgnoreCase(any(), any(), any(), any());
    }

    @Test
    void GetCommentsByUserId_UTCID04() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        when(commentRepository.findByUser_UserIdAndDeletedFalse(eq(ownerA.getUserId()), any())).thenReturn(comments(3));
        assertThat(commentService.getByUserId(ownerA.getUserId(), null, pageable).getContent()).hasSize(3);
        verify(commentRepository, never()).findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(any(), any(), any());
    }

    @Test
    void GetCommentsByUserId_UTCID05() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        when(commentRepository.findByUser_UserIdAndDeletedFalseAndContentContainingIgnoreCase(eq(ownerA.getUserId()), eq("bơ"), any()))
                .thenReturn(comments(1));
        assertThat(commentService.getByUserId(ownerA.getUserId(), "bơ", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetCommentsByUserId_UTCID06() {
        when(commentRepository.findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(eq(userB.getUserId()), eq(RecipeStatus.PUBLISHED), any()))
                .thenReturn(comments(0));
        PageResponse<RecipeCommentResponse> result = commentService.getByUserId(userB.getUserId(), null, pageable);
        assertThat(result.getContent()).isEmpty();
        verify(commentRepository, never()).countVisibleReplies(any());
    }
}
