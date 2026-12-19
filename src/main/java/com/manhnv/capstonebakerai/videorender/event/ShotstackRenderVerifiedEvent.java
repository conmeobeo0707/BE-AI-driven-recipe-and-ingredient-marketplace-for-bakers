package com.manhnv.capstonebakerai.videorender.event;

/**
 * Render details fetched from Shotstack, rather than trusted from the callback body. {@code billedSeconds} is what
 * Shotstack charges the render for (0 in the sandbox), null when it doesn't say.
 */
public record ShotstackRenderVerifiedEvent(
        String renderId, String status, String videoUrl, String errorMessage, Double billedSeconds) {

    public ShotstackRenderVerifiedEvent(String renderId, String status, String videoUrl, String errorMessage) {
        this(renderId, status, videoUrl, errorMessage, null);
    }
}
