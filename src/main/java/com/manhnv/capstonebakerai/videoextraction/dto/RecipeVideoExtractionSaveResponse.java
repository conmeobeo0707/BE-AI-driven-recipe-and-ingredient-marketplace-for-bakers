package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"recipe", "discrepancies", "sourceStats"})
public record RecipeVideoExtractionSaveResponse(
        RecipeResponse recipe,
        List<RecipeExtractionDiscrepancyResponse> discrepancies,
        @Schema(description = "Tỉ lệ nguồn thông tin lúc AI tạo recipe; null với job tạo trước khi có tính năng này",
                nullable = true)
        RecipeSourceStatsResponse sourceStats
) {
}
