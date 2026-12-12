package com.manhnv.capstonebakerai.catalog.service;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Counts how many recipe rows use each catalog item. Declared here so the catalog module does not
 * depend on recipe tables; the recipe module provides the implementation.
 * Each map holds only the ids that are used at least once (missing id = not used).
 */
public interface CatalogUsageCounter {

    Map<UUID, Long> countIngredientUsage(Collection<UUID> ingredientIds);

    // True when a published recipe lists the ingredient (what recommendations read).
    boolean isIngredientInPublishedRecipe(UUID ingredientId);

    Map<UUID, Long> countToolUsage(Collection<UUID> toolIds);

    Map<UUID, Long> countUnitUsage(Collection<UUID> unitIds);
}
