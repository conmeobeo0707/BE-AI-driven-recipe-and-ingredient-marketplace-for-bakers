package com.manhnv.capstonebakerai.recipe.repository;

import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface RecipeToolRepository extends JpaRepository<RecipeTool, UUID> {
    void deleteByRecipe_Id(UUID recipeId);

    List<RecipeTool> findByRecipe_Id(UUID recipeId);

    List<RecipeTool> findByRecipe_RecipeStatus(RecipeStatus status);

    boolean existsByRecipe_IdAndTool_Id(UUID recipeId, UUID toolId);

    @Query("select rt.tool.id, count(rt) from RecipeTool rt where rt.tool.id in :ids group by rt.tool.id")
    List<Object[]> countByToolIds(@Param("ids") Collection<UUID> ids);
}
