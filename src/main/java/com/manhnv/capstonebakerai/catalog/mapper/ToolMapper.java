package com.manhnv.capstonebakerai.catalog.mapper;

import com.manhnv.capstonebakerai.catalog.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.ToolResponse;
import com.manhnv.capstonebakerai.catalog.entity.Tool;

public class ToolMapper {

    public static ToolResponse toDTO(Tool entity) {
        if (entity == null) return null;
        return ToolResponse.builder()
                .id(entity.getId())
                .name(entity.getName())
                .status(entity.getStatus())
                .build();
    }

    public static Tool toEntity(ToolRequest request) {
        if (request == null) return null;
        Tool entity = new Tool();
        entity.setName(request.getName());
        return entity;
    }
}
