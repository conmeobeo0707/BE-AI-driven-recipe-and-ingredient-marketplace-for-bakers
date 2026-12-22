package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;

import java.util.UUID;

public interface RecipeVideoExtractionService {

    RecipeVideoExtractionJobResponse submit(UUID mediaId);

    RecipeVideoExtractionJobResponse getJob(UUID jobId);

    void failStaleJobs();

    RecipeVideoExtractionResponse preview(UUID mediaId);

    RecipeQualityResponse quality(UUID recipeId);
}
