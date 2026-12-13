package com.manhnv.capstonebakerai.videoextraction.mapper;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeExtractionDiscrepancyResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionSaveResponse;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeExtractionDiscrepancy;
import com.manhnv.capstonebakerai.videoextraction.entity.RecipeVideoExtractionJob;

public class RecipeVideoExtractionMapper {

    /** {@code result} is the saved recipe, filled in by the service only when the job succeeded. */
    public static RecipeVideoExtractionJobResponse toJobDTO(RecipeVideoExtractionJob entity, boolean reused,
                                                            RecipeVideoExtractionSaveResponse result) {
        if (entity == null) return null;
        return new RecipeVideoExtractionJobResponse(
                entity.getId(),
                entity.getMediaId(),
                entity.getStatus(),
                reused,
                entity.getRecipeId(),
                entity.getErrorCode(),
                entity.getErrorMessage(),
                entity.getCreatedAt(),
                entity.getFinishedAt(),
                result);
    }

    public static RecipeExtractionDiscrepancyResponse toDiscrepancyDTO(RecipeExtractionDiscrepancy entity) {
        if (entity == null) return null;
        return new RecipeExtractionDiscrepancyResponse(
                entity.getId(),
                entity.getType(),
                entity.getCause(),
                entity.getTargetKey(),
                entity.getRecipeIngredient() == null ? null : entity.getRecipeIngredient().getId(),
                entity.getStatedValue(),
                entity.getComputedValue(),
                entity.getEvidence(),
                entity.getMessage());
    }
}
