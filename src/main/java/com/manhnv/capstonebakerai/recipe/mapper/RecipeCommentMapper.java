package com.manhnv.capstonebakerai.recipe.mapper;

import com.manhnv.capstonebakerai.recipe.dto.request.RecipeCommentRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeCommentResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeComment;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;

public class RecipeCommentMapper {

    public static final String DELETED_CONTENT = "Bình luận đã bị xóa";

    public static RecipeCommentResponse toDTO(RecipeComment entity) {
        return toDTO(entity, 0);
    }

    public static RecipeCommentResponse toDTO(RecipeComment entity, long replyCount) {
        if (entity == null) return null;
        return RecipeCommentResponse.builder()
                .id(entity.getId())
                .recipeId(entity.getRecipe() != null ? entity.getRecipe().getId() : null)
                .userId(entity.getUser() != null ? entity.getUser().getUserId() : null)
                .user(entity.getUser() == null ? null : new UserSummaryResponse(
                        entity.getUser().getUserId(),
                        entity.getUser().getFullName(),
                        entity.getUser().getAvatarUrl()))
                .content(entity.isDeleted() ? DELETED_CONTENT : entity.getContent())
                .parentId(entity.getParent() != null ? entity.getParent().getId() : null)
                .deleted(entity.isDeleted())
                .replyCount(replyCount)
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    // The parent comment of a reply is set by the service once it has been checked.
    public static RecipeComment toEntity(RecipeCommentRequest request, Recipe recipe, User user) {
        if (request == null) return null;
        RecipeComment entity = new RecipeComment();
        entity.setRecipe(recipe);
        entity.setUser(user);
        entity.setContent(request.getContent().trim());
        return entity;
    }
}
