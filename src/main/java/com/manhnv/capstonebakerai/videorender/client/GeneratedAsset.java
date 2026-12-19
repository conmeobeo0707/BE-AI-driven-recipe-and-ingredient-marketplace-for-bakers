package com.manhnv.capstonebakerai.videorender.client;

/**
 * State of a Shotstack AI generation job ({@code POST /generate}, {@code GET /generate/{id}}).
 * {@code status} is queued, processing, done or failed; {@code url} is set when done.
 */
public record GeneratedAsset(String id, String status, String url, String error) {
    public boolean done() {
        return "done".equalsIgnoreCase(status) && url != null && !url.isBlank();
    }

    public boolean failed() {
        return "failed".equalsIgnoreCase(status);
    }
}
