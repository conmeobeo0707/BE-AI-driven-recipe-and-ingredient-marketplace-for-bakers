package com.manhnv.capstonebakerai.catalog.mapper;

import com.manhnv.capstonebakerai.catalog.dto.request.SaveIngredientAliasRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientAliasResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;

public class IngredientAliasMapper {

    public static IngredientAliasResponse toDTO(IngredientAlias entity) {
        if (entity == null) return null;
        return new IngredientAliasResponse(entity.getId(), entity.getIngredient().getId(), entity.getAlias(),
                entity.getNormalizedAlias(), entity.getLanguageCode(), entity.getCreatedAt());
    }

    // Copies the alias and language code as typed; the service then stores the tidied name,
    // its normalized form and the lower-cased language code.
    public static IngredientAlias toEntity(SaveIngredientAliasRequest request, Ingredient ingredient) {
        if (request == null) return null;
        IngredientAlias entity = new IngredientAlias();
        entity.setIngredient(ingredient);
        entity.setAlias(request.alias());
        entity.setLanguageCode(request.languageCode());
        return entity;
    }
}
