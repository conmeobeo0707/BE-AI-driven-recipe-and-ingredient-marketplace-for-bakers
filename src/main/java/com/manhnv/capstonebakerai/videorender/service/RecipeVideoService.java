package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.dto.request.CreateRecipeVideoRequest;
import com.manhnv.capstonebakerai.videorender.event.ShotstackRenderVerifiedEvent;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;

import java.util.UUID;

public interface RecipeVideoService {
    RecipeVideoRenderResponse createVideo(CreateRecipeVideoRequest request);

    void handleRenderResult(ShotstackRenderVerifiedEvent result);

    /** Cancels the in-progress render for a recipe (marks it FAILED) so a new one can be started. */
    RecipeVideoRenderResponse cancelProcessingRender(UUID recipeId);
}
