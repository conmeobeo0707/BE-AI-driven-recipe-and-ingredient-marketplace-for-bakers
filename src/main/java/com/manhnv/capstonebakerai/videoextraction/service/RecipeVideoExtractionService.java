package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeExtractionDiscrepancyResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;

import java.util.List;
import java.util.UUID;

public interface RecipeVideoExtractionService {

    RecipeVideoExtractionJobResponse submit(UUID mediaId);

    RecipeVideoExtractionJobResponse getJob(UUID jobId);

    void failStaleJobs();

    RecipeVideoExtractionResponse preview(UUID mediaId);

    List<RecipeExtractionDiscrepancyResponse> discrepancies(UUID recipeId);
}
