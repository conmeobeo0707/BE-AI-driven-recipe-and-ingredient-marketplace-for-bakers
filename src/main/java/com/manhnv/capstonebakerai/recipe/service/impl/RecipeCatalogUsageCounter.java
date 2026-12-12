package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.catalog.service.CatalogUsageCounter;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Usage of catalog items by recipe ingredients and recipe tools. */
@Service
@RequiredArgsConstructor
public class RecipeCatalogUsageCounter implements CatalogUsageCounter {

    private final RecipeIngredientRepository recipeIngredientRepository;
    private final RecipeToolRepository recipeToolRepository;

    @Override
    public Map<UUID, Long> countIngredientUsage(Collection<UUID> ingredientIds) {
        return toCountMap(recipeIngredientRepository.countByIngredientIds(ingredientIds));
    }

    @Override
    public boolean isIngredientInPublishedRecipe(UUID ingredientId) {
        return recipeIngredientRepository.existsByIngredient_IdAndRecipe_RecipeStatus(ingredientId, RecipeStatus.PUBLISHED);
    }

    @Override
    public Map<UUID, Long> countToolUsage(Collection<UUID> toolIds) {
        return toCountMap(recipeToolRepository.countByToolIds(toolIds));
    }

    @Override
    public Map<UUID, Long> countUnitUsage(Collection<UUID> unitIds) {
        return toCountMap(recipeIngredientRepository.countByUnitIds(unitIds));
    }

    private static Map<UUID, Long> toCountMap(List<Object[]> rows) {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }
}
