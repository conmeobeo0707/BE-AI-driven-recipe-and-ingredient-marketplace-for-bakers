package com.manhnv.capstonebakerai.recipe.mapper;

import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRatingRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeRatingResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeRating;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;

import java.util.Map;
import java.util.UUID;

public class RecipeRatingMapper {

    /** users.id of the customer who rated, or null. */
    public static UUID raterUserId(RecipeRating entity) {
        if (entity == null || entity.getCustomer() == null || entity.getCustomer().getUser() == null) return null;
        return entity.getCustomer().getUser().getUserId();
    }

    /** @param summariesByUserId pre-fetched (batched) summaries keyed by users.id; may be empty. */
    public static RecipeRatingResponse toDTO(RecipeRating entity, Map<UUID, UserSummaryResponse> summariesByUserId) {
        if (entity == null) return null;
        UUID userId = raterUserId(entity);
        return RecipeRatingResponse.builder()
                .id(entity.getId())
                .recipeId(entity.getRecipe() != null ? entity.getRecipe().getId() : null)
                .customerId(entity.getCustomer() != null ? entity.getCustomer().getId() : null)
                .userId(userId)
                .user(userId != null ? summariesByUserId.get(userId) : null)
                .score(entity.getScore())
                .createdAt(entity.getCreatedAt())
                .build();
    }

    public static RecipeRating toEntity(RecipeRatingRequest request, Recipe recipe, Customer customer) {
        if (request == null) return null;
        RecipeRating entity = new RecipeRating();
        entity.setRecipe(recipe);
        entity.setCustomer(customer);
        entity.setScore(request.getScore());
        return entity;
    }
}
