package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeExtractionDiscrepancyResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionSaveResponse;

import java.util.List;
import java.util.UUID;

public interface RecipeVideoExtractionService {

    RecipeVideoExtractionSaveResponse extractAndSave(UUID mediaId);

    RecipeVideoExtractionResponse preview(UUID mediaId);

    List<RecipeExtractionDiscrepancyResponse> discrepancies(UUID recipeId);
}
