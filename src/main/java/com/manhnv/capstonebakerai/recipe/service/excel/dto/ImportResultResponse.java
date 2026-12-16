package com.manhnv.capstonebakerai.recipe.service.excel.dto;

import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;

import java.util.List;

public record ImportResultResponse(boolean dryRun, int importedCount, List<RecipeResponse> recipes) {
}
