package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"jobId", "mediaId", "status", "recipeId", "errorCode", "errorMessage", "createdAt", "finishedAt", "reused", "result"})
public record RecipeVideoExtractionJobResponse(
        UUID jobId,
        UUID mediaId,
        @Schema(description = "PENDING, PROCESSING: đang xử lý, tiếp tục polling. SUCCEEDED: xem result. FAILED: xem errorCode")
        RecipeVideoExtractionJobStatus status,
        UUID recipeId,
        @Schema(description = "Mã lỗi khi FAILED, cùng bộ mã với các lỗi của API (vd AI_TIMEOUT, NOT_A_RECIPE)")
        String errorCode,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime finishedAt,
        @Schema(description = "true khi POST trả lại job đã có (cùng mediaId đang chạy hoặc đã SUCCEEDED), không tạo job mới và không trừ điểm. Luôn false ở GET job")
        boolean reused,
        @Schema(description = "Chỉ có khi SUCCEEDED; giống response cũ của POST (recipe + discrepancies)")
        RecipeVideoExtractionSaveResponse result
) {
}
