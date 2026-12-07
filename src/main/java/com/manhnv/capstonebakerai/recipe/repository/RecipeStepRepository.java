package com.manhnv.capstonebakerai.recipe.repository;

import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface RecipeStepRepository extends JpaRepository<RecipeStep, UUID> {
    List<RecipeStep> findByRecipe_IdOrderByStepNumberAsc(UUID recipeId);

    Page<RecipeStep> findByInstructionContainingIgnoreCase(String instruction, Pageable pageable);

    Page<RecipeStep> findByRecipe_IdAndInstructionContainingIgnoreCase(UUID recipeId, String instruction, Pageable pageable);

    Page<RecipeStep> findByRecipe_Id(UUID recipeId, Pageable pageable);

    Page<RecipeStep> findByRecipe_RecipeStatus(RecipeStatus status, Pageable pageable);

    Page<RecipeStep> findByRecipe_RecipeStatusAndInstructionContainingIgnoreCase(RecipeStatus status, String instruction, Pageable pageable);

    interface RecipeStepCount {
        UUID getRecipeId();
        long getTotal();
    }

    @Query("select s.recipe.id as recipeId, count(s) as total from RecipeStep s "
            + "where s.recipe.id in :recipeIds group by s.recipe.id")
    List<RecipeStepCount> countByRecipeIds(@Param("recipeIds") Collection<UUID> recipeIds);
}