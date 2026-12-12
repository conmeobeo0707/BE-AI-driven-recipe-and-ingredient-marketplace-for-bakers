package com.manhnv.capstonebakerai.recommendation.event;

import java.util.UUID;

/**
 * Staff changed data every customer's recommendations are built from: an ingredient (name, vegetarian status,
 * allergens) or a published recipe (status, content, ingredients). The cached recipe catalog and every cached list
 * are dropped once the change is committed, so a vegetarian or allergic customer never waits for the cache
 * to expire before a recipe that no longer suits them disappears.
 *
 * @param ingredientId the ingredient that changed; caches are then kept when no published recipe uses it.
 *                     null when a published recipe changed (caches are always dropped).
 */
public record RecommendationDataChangedEvent(UUID ingredientId) {

    // A published recipe changed.
    public RecommendationDataChangedEvent() {
        this(null);
    }
}
