package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;

import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"recipe", "discrepancies"})
public record RecipeVideoExtractionSaveResponse(
        RecipeResponse recipe,
        List<RecipeExtractionDiscrepancyResponse> discrepancies
) {
}
