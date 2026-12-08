package com.manhnv.capstonebakerai.allergen.repository;

import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergen;
import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergenId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface IngredientAllergenRepository extends JpaRepository<IngredientAllergen, IngredientAllergenId> {

    List<IngredientAllergen> findAllByIngredientId(UUID ingredientId);

    List<IngredientAllergen> findAllByIngredientIdIn(Collection<UUID> ingredientIds);

    void deleteAllByIngredientId(UUID ingredientId);
}
