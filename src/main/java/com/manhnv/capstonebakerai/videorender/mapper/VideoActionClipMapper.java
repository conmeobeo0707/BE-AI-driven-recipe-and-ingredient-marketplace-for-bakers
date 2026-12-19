package com.manhnv.capstonebakerai.videorender.mapper;

import com.manhnv.capstonebakerai.videorender.dto.response.VideoActionClipResponse;
import com.manhnv.capstonebakerai.videorender.entity.VideoActionClip;

public class VideoActionClipMapper {

    public static VideoActionClipResponse toDTO(VideoActionClip entity) {
        if (entity == null) return null;
        return VideoActionClipResponse.builder()
                .id(entity.getId())
                .actionCode(entity.getActionCode())
                .variant(entity.getVariant())
                .prompt(entity.getPrompt())
                .status(entity.getStatus())
                .url(entity.getUrl())
                .lengthSeconds(entity.getLengthSeconds())
                .errorMessage(entity.getErrorMessage())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
