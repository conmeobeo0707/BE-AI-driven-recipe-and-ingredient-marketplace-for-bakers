package com.manhnv.capstonebakerai.videoextraction.repository;

import com.manhnv.capstonebakerai.videoextraction.entity.RecipeExtractionDiscrepancy;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RecipeExtractionDiscrepancyRepository extends JpaRepository<RecipeExtractionDiscrepancy, UUID> {

    @EntityGraph(attributePaths = "recipeIngredient")
    List<RecipeExtractionDiscrepancy> findByRecipe_IdOrderByCreatedAtAscIdAsc(UUID recipeId);

    @Modifying
    @Query("delete from RecipeExtractionDiscrepancy x where x.recipe.id = :recipeId")
    int deleteByRecipeId(@Param("recipeId") UUID recipeId);
}
