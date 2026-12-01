package com.manhnv.capstonebakerai.recipe.mapper;

import com.manhnv.capstonebakerai.recipe.dto.response.RecipeCommentResponse;
import com.manhnv.capstonebakerai.recipe.entity.RecipeComment;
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
}
