package com.manhnv.capstonebakerai.allergen.repository;

import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergen;
import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergenId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface IngredientAllergenRepository extends JpaRepository<IngredientAllergen, IngredientAllergenId> {

    List<IngredientAllergen> findAllByIngredientId(UUID ingredientId);

    List<IngredientAllergen> findAllByIngredientIdIn(Collection<UUID> ingredientIds);

    void deleteAllByIngredientId(UUID ingredientId);

    // Rows of [recipe id, allergen id]: every allergen of every ingredient the recipes use, without repeats.
    @Query("SELECT DISTINCT ri.recipe.id, ia.allergenId FROM RecipeIngredient ri, IngredientAllergen ia "
            + "WHERE ia.ingredientId = ri.ingredient.id AND ri.recipe.id IN :recipeIds")
    List<Object[]> findAllergenIdsByRecipeIds(@Param("recipeIds") Collection<UUID> recipeIds);
}
