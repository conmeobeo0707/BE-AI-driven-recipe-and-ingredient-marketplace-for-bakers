package com.manhnv.capstonebakerai.videorender.mapper;

import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;

public class RecipeVideoRenderMapper {

    public static RecipeVideoRenderResponse toDTO(RecipeVideoRender entity) {
        if (entity == null) return null;
        return RecipeVideoRenderResponse.builder()
                .id(entity.getId())
                .recipeId(entity.getRecipeId())
                .renderId(entity.getRenderId())
                .status(entity.getStatus())
                .videoUrl(entity.getVideoUrl())
                .build();
    }
}
