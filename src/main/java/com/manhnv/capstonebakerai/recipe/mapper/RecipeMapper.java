package com.manhnv.capstonebakerai.recipe.mapper;

import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeSummaryResponse;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeIngredientItemResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeToolItemResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.catalog.entity.Tool;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public class RecipeMapper {

    public static RecipeResponse toDTO(Recipe entity) {
        if (entity == null) return null;
        return RecipeResponse.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getUserId() : null)
                .categoryId(entity.getRecipeCategory() != null ? entity.getRecipeCategory().getId() : null)
                .title(entity.getTitle())
                .description(entity.getDescription())
                .videoId(entity.getMedia() != null ? entity.getMedia().getId() : null)
                .videoUrl(entity.getMedia() != null ? entity.getMedia().getUrl() : null)
                .imageIds(entity.getImages() != null
                        ? entity.getImages().stream().map(image -> image.getMedia().getId()).toList()
                        : Collections.emptyList())
                .imageUrls(entity.getImages() != null
                        ? entity.getImages().stream().map(image -> image.getMedia().getUrl()).toList()
                        : Collections.emptyList())
                .difficulty(entity.getDifficulty())
                .prepTimeMinutes(entity.getPrepTimeMinutes())
                .cookTimeMinutes(entity.getCookTimeMinutes())
                .servings(entity.getServings())
                .averageRating(entity.getAverageRating())
                .recipeStatus(entity.getRecipeStatus())
                .createdAt(entity.getCreatedAt())
                .publishedAt(entity.getPublishedAt())
                .viewCount(entity.getViewCount())
                .bookmarkCount(entity.getBookmarkCount())
                .ratingCount(entity.getRatingCount())
                .tools(entity.getTools() != null
                        ? entity.getTools().stream().map(RecipeMapper::toToolResponse).collect(Collectors.toList())
                        : Collections.emptyList())
                .ingredients(entity.getIngredients() != null
                        ? entity.getIngredients().stream().map(RecipeMapper::toIngredientResponse).collect(Collectors.toList())
                        : Collections.emptyList())
                .steps(entity.getSteps() != null
                        ? entity.getSteps().stream().map(RecipeStepMapper::toDTO).collect(Collectors.toList())
                        : Collections.emptyList())
                .build();
    }

    public static RecipeSummaryResponse toSummary(Recipe entity, UserSummaryResponse user,
                                                  List<RecipeImage> images, long stepCount) {
        if (entity == null) return null;
        return RecipeSummaryResponse.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getUserId() : null)
                .user(user)
                .categoryId(entity.getRecipeCategory() != null ? entity.getRecipeCategory().getId() : null)
                .title(entity.getTitle())
                .description(entity.getDescription())
                .videoId(entity.getMedia() != null ? entity.getMedia().getId() : null)
                .videoUrl(entity.getMedia() != null ? entity.getMedia().getUrl() : null)
                .imageIds(images.stream().map(image -> image.getMedia().getId()).toList())
                .imageUrls(images.stream().map(image -> image.getMedia().getUrl()).toList())
                .difficulty(entity.getDifficulty())
                .prepTimeMinutes(entity.getPrepTimeMinutes())
                .cookTimeMinutes(entity.getCookTimeMinutes())
                .servings(entity.getServings())
                .averageRating(entity.getAverageRating())
                .recipeStatus(entity.getRecipeStatus())
                .createdAt(entity.getCreatedAt())
                .publishedAt(entity.getPublishedAt())
                .viewCount(entity.getViewCount())
                .bookmarkCount(entity.getBookmarkCount())
                .ratingCount(entity.getRatingCount())
                .stepCount(stepCount)
                .build();
    }

    public static Recipe toEntity(RecipeRequest request) {
        if (request == null) return null;
        Recipe entity = new Recipe();
        entity.setTitle(request.getTitle());
        entity.setDescription(request.getDescription());
        entity.setDifficulty(request.getDifficulty());
        entity.setPrepTimeMinutes(request.getPrepTimeMinutes());
        entity.setCookTimeMinutes(request.getCookTimeMinutes());
        entity.setServings(request.getServings());
        entity.setRecipeStatus(request.getRecipeStatus());
        return entity;
    }

    private static RecipeToolItemResponse toToolResponse(RecipeTool link) {
        Tool tool = link.getTool();
        return RecipeToolItemResponse.builder()
                .id(link.getId())
                .toolId(tool.getId())
                .toolName(tool.getName())
                .toolStatus(tool.getStatus())
                .note(link.getNote())
                .quantity(link.getQuantity())
                .build();
    }

    private static RecipeIngredientItemResponse toIngredientResponse(RecipeIngredient link) {
        Ingredient ingredient = link.getIngredient();
        return RecipeIngredientItemResponse.builder()
                .id(link.getId())
                .ingredientId(ingredient.getId())
                .ingredientName(ingredient.getName())
                .ingredientStatus(ingredient.getStatus())
                .note(link.getNote())
                .unitId(link.getUnit() == null ? null : link.getUnit().getId())
                .unitName(link.getUnit() == null ? null : link.getUnit().getName())
                .quantity(link.getQuantity())
                .build();
    }
}
