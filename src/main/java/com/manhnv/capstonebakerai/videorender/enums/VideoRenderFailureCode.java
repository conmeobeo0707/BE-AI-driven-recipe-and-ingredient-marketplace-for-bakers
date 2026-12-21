package com.manhnv.capstonebakerai.videorender.enums;

/**
 * Why a render ended FAILED, stored on the render and returned as {@code errorCode} by the status API so the app
 * picks its own message; {@code errorMessage} keeps the raw detail for the logs.
 */
public enum VideoRenderFailureCode {
    /** The user cancelled the render. */
    CANCELLED_BY_USER,
    /** The AI could not design the video or write its script; trying again later usually works. */
    SCRIPT_GENERATION_FAILED,
    /** The video service ran out of credits; an administrator has to top it up. */
    RENDER_CREDIT_EXHAUSTED,
    /** The request was refused because too many videos were being prepared; nothing was spent. */
    RENDER_QUEUE_FULL,
    /** The server restarted while the video was being prepared. */
    RENDER_INTERRUPTED,
    /** Any other failure, including a render that took too long. */
    RENDER_FAILED
}
