package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.dto.request.CreateRecipeVideoRequest;
import com.manhnv.capstonebakerai.videorender.event.ShotstackRenderVerifiedEvent;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;

import java.util.UUID;

public interface RecipeVideoService {
    /**
     * Saves the render as PLANNING and returns at once; {@link #planRender} then runs in the background.
     * Planning and Shotstack errors end the render as FAILED with a notification.
     */
    RecipeVideoRenderResponse createVideo(CreateRecipeVideoRequest request);

    /**
     * Designs the video and writes its script with the LLM, requests the AI clips it needs and leaves the render
     * as GENERATING_CLIPS for {@link #continueRender} to send. Does nothing once the render is cancelled.
     */
    void planRender(UUID renderEntityId);

    /** Fails renders stuck in PLANNING (the server restarted while planning them). Called by the poller. */
    void failStalledPlanning();

    /**
     * Fails renders still PROCESSING too long after they were sent to Shotstack (status calls, the download or the
     * upload keep failing), with a notification, so a new video can be requested. Called by the poller.
     */
    void failStalledProcessing();

    void handleRenderResult(ShotstackRenderVerifiedEvent result);

    /** The latest render of a recipe, whatever its status; 404 when none was ever requested. */
    RecipeVideoRenderResponse getLatestRender(UUID recipeId);

    /** Cancels the in-progress render for a recipe (marks it FAILED) so a new one can be started. */
    RecipeVideoRenderResponse cancelProcessingRender(UUID recipeId);

    /** Sends a GENERATING_CLIPS render to Shotstack once its clips are ready (or waited too long). Called by the poller. */
    void continueRender(UUID renderEntityId);
}
