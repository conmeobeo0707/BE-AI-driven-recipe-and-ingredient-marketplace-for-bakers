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
    private String errorMessage;
    private Instant createdAt;
    private Instant completedAt;
}
