package com.manhnv.capstonebakerai.catalog.mapper;

import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;

public class IngredientMapper {

    public static IngredientResponse toDTO(Ingredient entity) {
        if (entity == null) return null;
        return IngredientResponse.builder()
                .id(entity.getId())
                .name(entity.getName())
                .status(entity.getStatus())
                .vegetarianStatus(entity.getVegetarianStatus())
                .build();
    }

    public static Ingredient toEntity(IngredientRequest request) {
        if (request == null) return null;
        Ingredient entity = new Ingredient();
        entity.setName(request.getName());
        return entity;
    }
}
