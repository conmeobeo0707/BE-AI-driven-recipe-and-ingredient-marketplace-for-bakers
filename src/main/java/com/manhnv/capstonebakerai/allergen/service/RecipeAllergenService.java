package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// A recipe's allergens are not stored: they come from the allergens of the ingredients it uses.
public interface RecipeAllergenService {

    List<AllergenResponse> getByRecipeId(UUID recipeId);

    // Recipes without allergens are absent from the map.
    Map<UUID, Set<UUID>> getAllergenIdsByRecipeIds(Collection<UUID> recipeIds);

    // The allergens of the signed-in customer; empty for guests and every other role.
    Set<UUID> currentCustomerAllergenIds();
}
