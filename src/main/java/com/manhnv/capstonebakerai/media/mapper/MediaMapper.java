package com.manhnv.capstonebakerai.media.mapper;

import com.manhnv.capstonebakerai.media.dto.response.MediaResponse;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;

public class MediaMapper {

    public static MediaResponse toDTO(Media entity) {
        if (entity == null) return null;
        return toDTO(entity, entity.getStatus());
    }

    /** Same as {@link #toDTO(Media)} but reports the given status, e.g. DELETING while a delete is in progress. */
    public static MediaResponse toDTO(Media entity, MediaStatus status) {
        if (entity == null) return null;
        return MediaResponse.builder()
                .id(entity.getId())
                .url(entity.getUrl())
                .type(entity.getType())
                .status(status)
                .build();
    }
}
