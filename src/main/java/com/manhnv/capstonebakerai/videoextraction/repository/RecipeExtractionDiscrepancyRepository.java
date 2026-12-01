package com.manhnv.capstonebakerai.videoextraction.repository;

import com.manhnv.capstonebakerai.videoextraction.entity.RecipeExtractionDiscrepancy;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RecipeExtractionDiscrepancyRepository extends JpaRepository<RecipeExtractionDiscrepancy, UUID> {

    @EntityGraph(attributePaths = "recipeIngredient")
    List<RecipeExtractionDiscrepancy> findByRecipe_IdOrderByCreatedAtAscIdAsc(UUID recipeId);
}
