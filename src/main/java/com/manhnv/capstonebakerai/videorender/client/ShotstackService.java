package com.manhnv.capstonebakerai.videorender.client;

import com.manhnv.capstonebakerai.videorender.dto.request.ShotstackWebhookRequest;

import java.util.Map;

public interface ShotstackService {
    String createRender(Map<String, Object> edit);

    void handleWebhook(ShotstackWebhookRequest webhook);

    byte[] downloadOutput(String url);

    /**
     * Actively checks a render's status with Shotstack and publishes the same
     * {@code ShotstackRenderVerifiedEvent} the webhook would — a fallback for when Shotstack's
     * callback never arrives (e.g. a dev-only ngrok tunnel that isn't running), driven by
     * {@code RecipeVideoRenderPoller} instead of an inbound webhook call.
     */
    void pollAndPublish(String renderId);

    /**
     * Starts an AI generation job ({@code POST /generate}). The same {@code idempotencyKey} never bills
     * twice; an identical request already generated comes back done at once, also free.
     */
    GeneratedAsset generate(Map<String, Object> request, String idempotencyKey);

    /** Current state of a generation job ({@code GET /generate/{id}}). */
    GeneratedAsset getGeneration(String generationId);

    /** Credits {@link #generate} would charge for the request ({@code POST /generate/quote}); asking is free. */
    Double quote(Map<String, Object> request);

    /** Length in seconds of a public audio or video file ({@code GET /probe/{url}}); 0 when it has none. */
    double mediaSeconds(String url);
}
