package com.manhnv.capstonebakerai.recipe.mapper;

import com.manhnv.capstonebakerai.recipe.dto.request.RecipeIngredientRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeIngredientResponse;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnit;

public class RecipeIngredientMapper {

    public static RecipeIngredientResponse toDTO(RecipeIngredient entity) {
        if (entity == null) return null;
        Ingredient ingredient = entity.getIngredient();
        MeasurementUnit unit = entity.getUnit();
        return RecipeIngredientResponse.builder()
                .id(entity.getId())
                .recipeId(entity.getRecipe().getId())
                .ingredientId(ingredient.getId())
                .ingredientName(ingredient.getName())
                .ingredientStatus(ingredient.getStatus())
                .note(entity.getNote())
                .quantity(entity.getQuantity())
                .unitId(unit == null ? null : unit.getId())
                .unitName(unit == null ? null : unit.getName())
                .build();
    }

    public static RecipeIngredient toEntity(RecipeIngredientRequest request) {
        if (request == null) return null;
        RecipeIngredient entity = new RecipeIngredient();
        entity.setQuantity(request.getQuantity());
        entity.setNote(request.getNote());
        return entity;
    }
}
