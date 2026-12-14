package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.videoextraction.enums.RecipeVideoExtractionJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"jobId", "mediaId", "status", "reused", "recipeId", "errorCode", "errorMessage", "createdAt", "finishedAt", "result"})
public record RecipeVideoExtractionJobResponse(
        UUID jobId,
        UUID mediaId,
        @Schema(description = "PENDING, PROCESSING: đang xử lý, tiếp tục polling. SUCCEEDED: xem result. FAILED: xem errorCode")
        RecipeVideoExtractionJobStatus status,
        @Schema(description = "Chỉ có ý nghĩa ở POST. true: trả lại job cũ cùng mediaId (đang chạy hoặc đã SUCCEEDED), lần này không trừ điểm. false: job mới vừa tạo và đã trừ điểm. GET job luôn trả false.")
        boolean reused,
        UUID recipeId,
        @Schema(description = "Mã lỗi khi FAILED, cùng bộ mã với các lỗi của API (vd AI_TIMEOUT, NOT_A_RECIPE)")
        String errorCode,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime finishedAt,
        @Schema(description = "Chỉ có khi SUCCEEDED và recipe còn tồn tại: recipe + discrepancies + sourceStats")
        RecipeVideoExtractionSaveResponse result
) {
}
