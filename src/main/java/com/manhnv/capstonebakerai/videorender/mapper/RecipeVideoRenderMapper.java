package com.manhnv.capstonebakerai.videorender.mapper;

import com.manhnv.capstonebakerai.videorender.enums.VideoRenderFailureCode;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;

public class RecipeVideoRenderMapper {
    /**
     * A render still waiting for its AI clips has not been sent to Shotstack yet: its render_id column
     * (unique, not null) holds this prefix plus a random id until the real Shotstack id replaces it.
     */
    public static final String PENDING_RENDER_PREFIX = "pending-";

    public static RecipeVideoRenderResponse toDTO(RecipeVideoRender entity) {
        return toDTO(entity, null);
    }

    /** @param clips how far the AI clips of a waiting render are; null when it isn't waiting for any */
    public static RecipeVideoRenderResponse toDTO(RecipeVideoRender entity, VideoClipLibrary.Progress clips) {
        if (entity == null) return null;
        String renderId = entity.getRenderId();
        return RecipeVideoRenderResponse.builder()
                .id(entity.getId())
                .recipeId(entity.getRecipeId())
                .renderId(renderId == null || renderId.startsWith(PENDING_RENDER_PREFIX) ? null : renderId)
                .status(entity.getStatus())
                .videoUrl(entity.getVideoUrl())
                .clipsFinished(clips == null ? null : clips.finished())
                .clipsTotal(clips == null ? null : clips.total())
                .errorCode(errorCode(entity))
                .errorMessage(entity.getErrorMessage())
                .createdAt(entity.getCreatedAt())
                .completedAt(entity.getCompletedAt())
                .build();
    }

    /** A FAILED render saved before error_code existed is given the code its stored message stands for. */
    private static String errorCode(RecipeVideoRender entity) {
        if (entity.getErrorCode() != null || !"FAILED".equals(entity.getStatus())) return entity.getErrorCode();
        return "Cancelled by user".equals(entity.getErrorMessage())
                ? VideoRenderFailureCode.CANCELLED_BY_USER.name() : VideoRenderFailureCode.RENDER_FAILED.name();
    }
}
