package com.manhnv.capstonebakerai.suggestion.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Send either ingredientIds (types only, the original form) or ingredients (each with an optional amount),
 * not both. The service checks the either/or rule and the amounts.
 */
public record RecipeSuggestionRequest(
        @Size(max = 20) List<@NotNull UUID> ingredientIds,
        @Size(max = 20) List<@NotNull @Valid IngredientAmount> ingredients,
        @Min(1) @Max(5) Integer limit,
        // true: only vegetarian recipes (every ingredient tagged VEGETARIAN); false: every recipe;
        // null: follow the customer's diet preference.
        Boolean vegetarianOnly
) {

    public RecipeSuggestionRequest(List<UUID> ingredientIds, List<IngredientAmount> ingredients, Integer limit) {
        this(ingredientIds, ingredients, limit, null);
    }

    /** quantity and unitId go together: both set, or both null when the customer does not know the amount. */
    public record IngredientAmount(
            @NotNull UUID ingredientId,
            BigDecimal quantity,
            UUID unitId
    ) {
    }
}
