package com.manhnv.capstonebakerai.report.enums;

import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;

import java.util.Arrays;
import java.util.Set;

import static com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode.*;

/** Groups AI failures by what the admin can do about them. */
public enum AiErrorGroup {
    /** Out of quota or queue full: raise the quota or the capacity. */
    CAPACITY(AI_QUOTA_EXCEEDED, EXTRACTION_BUSY),
    /** The AI service or our own processing failed: check the service and the logs. */
    SYSTEM(AI_TIMEOUT, AI_UNAVAILABLE, AI_INVALID_RESPONSE, EXTRACTION_FAILED),
    /** The customer's file is unsuitable: guide customers to choose a better one. */
    INPUT(NOT_A_RECIPE, AI_REFUSED, VIDEO_NOT_READABLE, VIDEO_TOO_LARGE, VIDEO_TOO_LONG),
    /** No cause recorded, or one that is not classified yet. */
    UNKNOWN;

    private final Set<RecipeVideoExtractionErrorCode> codes;

    AiErrorGroup(RecipeVideoExtractionErrorCode... codes) {
        this.codes = Set.of(codes);
    }

    public static AiErrorGroup of(String errorCode) {
        return Arrays.stream(values())
                .filter(group -> group.codes.stream().anyMatch(code -> code.name().equals(errorCode)))
                .findFirst()
                .orElse(UNKNOWN);
    }
}
