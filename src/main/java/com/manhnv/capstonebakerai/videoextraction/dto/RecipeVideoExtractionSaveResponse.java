package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import io.swagger.v3.oas.annotations.media.Schema;


@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"recipe", "quality"})
public record RecipeVideoExtractionSaveResponse(
        RecipeResponse recipe,
        @Schema(description = "summary và warnings; nguồn từng thông tin lấy ở GET .../recipes/{recipeId}/quality. "
                + "Recipe tạo trước khi có tính năng này không có summary")
        RecipeQualityResponse quality
) {
}
