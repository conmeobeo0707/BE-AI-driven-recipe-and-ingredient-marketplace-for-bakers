package com.manhnv.capstonebakerai.recommendation.event;

/**
 * Staff changed data every customer's recommendations are built from: an ingredient (name, vegetarian status,
 * allergens) or a published recipe (status, content, ingredients). The cached recipe catalog and every cached list
 * are dropped once the change is committed, so a vegetarian or allergic customer never waits for the cache
 * to expire before a recipe that no longer suits them disappears.
 */
public record RecommendationDataChangedEvent() {
}
