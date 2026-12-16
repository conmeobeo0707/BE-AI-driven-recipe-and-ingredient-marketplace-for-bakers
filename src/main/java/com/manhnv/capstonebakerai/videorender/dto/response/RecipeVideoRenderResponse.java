package com.manhnv.capstonebakerai.videorender.dto.response;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class RecipeVideoRenderResponse {
    private UUID id;
    private UUID recipeId;
    private String renderId;
    private String status;
    private String videoUrl;
}
