package com.manhnv.capstonebakerai.recipe.repository;

import com.manhnv.capstonebakerai.recipe.entity.RecipeComment;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface RecipeCommentRepository extends JpaRepository<RecipeComment, UUID> {

    String VISIBLE = "(c.deleted = false or exists (select 1 from RecipeComment r where r.parent = c))";
    String CONTENT_MATCHES = "c.deleted = false and lower(c.content) like lower(concat('%', :search, '%'))";

    Page<RecipeComment> findByDeletedFalse(Pageable pageable);
    Page<RecipeComment> findByDeletedFalseAndContentContainingIgnoreCase(String content, Pageable pageable);

    Page<RecipeComment> findByUser_UserIdAndDeletedFalse(UUID userId, Pageable pageable);
    Page<RecipeComment> findByUser_UserIdAndDeletedFalseAndContentContainingIgnoreCase(UUID userId, String content, Pageable pageable);

    // Same lists limited to one recipe status, for callers that may only see PUBLISHED recipes.
    Page<RecipeComment> findByDeletedFalseAndRecipe_RecipeStatus(RecipeStatus status, Pageable pageable);
    Page<RecipeComment> findByDeletedFalseAndRecipe_RecipeStatusAndContentContainingIgnoreCase(
            RecipeStatus status, String content, Pageable pageable);
    Page<RecipeComment> findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatus(UUID userId, RecipeStatus status, Pageable pageable);
    Page<RecipeComment> findByUser_UserIdAndDeletedFalseAndRecipe_RecipeStatusAndContentContainingIgnoreCase(
            UUID userId, RecipeStatus status, String content, Pageable pageable);

    @Query("select c from RecipeComment c where c.recipe.id = :recipeId and c.parent is null and " + VISIBLE)
    Page<RecipeComment> findVisibleRootsByRecipeId(@Param("recipeId") UUID recipeId, Pageable pageable);

    @Query("select c from RecipeComment c where c.recipe.id = :recipeId and c.parent is null and " + CONTENT_MATCHES)
    Page<RecipeComment> searchRootsByRecipeId(@Param("recipeId") UUID recipeId, @Param("search") String search, Pageable pageable);

    @Query("select c from RecipeComment c where c.parent.id = :parentId and " + VISIBLE)
    Page<RecipeComment> findVisibleRepliesByParentId(@Param("parentId") UUID parentId, Pageable pageable);

    @Query("select c from RecipeComment c where c.parent.id = :parentId and " + CONTENT_MATCHES)
    Page<RecipeComment> searchRepliesByParentId(@Param("parentId") UUID parentId, @Param("search") String search, Pageable pageable);

    @Query("select c.parent.id as parentId, count(c) as total from RecipeComment c "
            + "where c.parent.id in :parentIds and " + VISIBLE + " group by c.parent.id")
    List<ReplyCount> countVisibleReplies(@Param("parentIds") Collection<UUID> parentIds);

    interface ReplyCount {
        UUID getParentId();
        long getTotal();
    }
}
