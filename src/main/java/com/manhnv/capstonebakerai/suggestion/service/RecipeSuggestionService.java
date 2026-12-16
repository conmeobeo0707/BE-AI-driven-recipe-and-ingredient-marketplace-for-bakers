package com.manhnv.capstonebakerai.suggestion.service;

import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionRequest;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionResponse;

import java.util.List;
import java.util.UUID;

public interface RecipeSuggestionService {

    RecipeSuggestionResponse suggest(
            List<UUID> ingredientIds,
            Integer requestedLimit
    );

    /** ingredientIds or ingredients (with optional amounts), not both. */
    RecipeSuggestionResponse suggest(RecipeSuggestionRequest request);
}
