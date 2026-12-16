package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface IngredientAllergenService {

    List<AllergenResponse> getByIngredientId(UUID ingredientId);

    // Ingredients without allergens are absent from the map.
    Map<UUID, List<AllergenResponse>> getByIngredientIds(Collection<UUID> ingredientIds);

    // Makes allergenIds the ingredient's whole set. Newly added allergens must exist and be active.
    void replace(UUID ingredientId, Set<UUID> allergenIds);

    void removeAll(UUID ingredientId);
}
