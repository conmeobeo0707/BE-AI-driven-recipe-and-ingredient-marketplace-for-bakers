package com.manhnv.capstonebakerai.warehouse.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.manhnv.capstonebakerai.warehouse.entity.StocktakeItem;

/**
 * One lot line of a stocktake: every field of {@link StocktakeItem} stays at the top level
 * (via {@link JsonUnwrapped}), plus the lot code and product name. Each is null when the lot or
 * product no longer exists.
 */
public record StocktakeItemResponse(
        @JsonUnwrapped StocktakeItem item,
        String lotCode,
        String productName) {
}
