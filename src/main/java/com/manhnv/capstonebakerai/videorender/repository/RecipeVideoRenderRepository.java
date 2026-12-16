package com.manhnv.capstonebakerai.videorender.repository;

import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecipeVideoRenderRepository extends JpaRepository<RecipeVideoRender, UUID> {
    Optional<RecipeVideoRender> findByRenderId(String renderId);

    boolean existsByRecipeIdAndStatus(UUID recipeId, String status);

    Optional<RecipeVideoRender> findByRecipeIdAndStatus(UUID recipeId, String status);

    List<RecipeVideoRender> findAllByStatus(String status);

    @Modifying
    @Query("delete from RecipeVideoRender x where x.recipeId = :recipeId")
    int deleteByRecipeId(@Param("recipeId") UUID recipeId);
}
