package com.manhnv.capstonebakerai.videorender.dto.response;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Builder
public class RecipeVideoRenderResponse {
    private UUID id;
    private UUID recipeId;
    private String renderId;
    private String status;
    private String videoUrl;
    /** Only while GENERATING_CLIPS: AI clips finished so far, out of those the video needs. */
    private Integer clipsFinished;
    private Integer clipsTotal;
    /** Only when FAILED: why, a VideoRenderFailureCode name such as CANCELLED_BY_USER. */
    private String errorCode;
    /** Raw detail of a failure, for the logs; not meant to be shown to users. */
    private String errorMessage;
    private Instant createdAt;
    private Instant completedAt;
}
