package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.SaveIngredientAliasRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientAliasResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;

import java.util.List;
import java.util.UUID;

// Ingredient names and aliases share one name space: a normalized name belongs to at most one ingredient,
// whether it is that ingredient's own name or one of its aliases.
public interface IngredientAliasService {

    List<IngredientAliasResponse> getAliases(UUID ingredientId);

    IngredientAliasResponse add(UUID ingredientId, SaveIngredientAliasRequest request);

    IngredientAliasResponse update(UUID ingredientId, UUID aliasId, SaveIngredientAliasRequest request);

    void delete(UUID ingredientId, UUID aliasId);

    // Used when an ingredient or a recipe is saved together with new names for an ingredient.
    // Names the ingredient already has are skipped; a name owned by another ingredient fails the whole save.
    List<IngredientAliasResponse> addAll(Ingredient ingredient, List<SaveIngredientAliasRequest> requests);

    void ensureIngredientNameAvailable(String normalized, UUID ingredientId);

    String validName(String name);

    void lockNameRegistry();
}
