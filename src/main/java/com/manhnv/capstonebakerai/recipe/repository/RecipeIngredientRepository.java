package com.manhnv.capstonebakerai.recipe.repository;

import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface RecipeIngredientRepository extends JpaRepository<RecipeIngredient, UUID> {
    void deleteByRecipe_Id(UUID recipeId);

    List<RecipeIngredient> findByRecipe_Id(UUID recipeId);

    List<RecipeIngredient> findByRecipe_RecipeStatus(RecipeStatus status);

    boolean existsByRecipe_IdAndIngredient_Id(UUID recipeId, UUID ingredientId);

    boolean existsByIngredient_IdAndRecipe_RecipeStatus(UUID ingredientId, RecipeStatus status);

    @Query("select ri.ingredient.id, count(ri) from RecipeIngredient ri where ri.ingredient.id in :ids group by ri.ingredient.id")
    List<Object[]> countByIngredientIds(@Param("ids") Collection<UUID> ids);

    @Query("select ri.unit.id, count(ri) from RecipeIngredient ri where ri.unit.id in :ids group by ri.unit.id")
    List<Object[]> countByUnitIds(@Param("ids") Collection<UUID> ids);

    // (recipe id, vegetarian status of one of its ingredients), one row per recipe line.
    @Query("select ri.recipe.id, ri.ingredient.vegetarianStatus from RecipeIngredient ri where ri.recipe.id in :recipeIds")
    List<Object[]> findVegetarianStatusesByRecipeIds(@Param("recipeIds") Collection<UUID> recipeIds);
}
