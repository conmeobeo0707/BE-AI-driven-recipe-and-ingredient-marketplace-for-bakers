package com.manhnv.capstonebakerai.media.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

public record VideoUploadUrlResponse(
        @Schema(description = "Gửi lại khi gọi /api/v1/media/videos/complete")
        String uploadId,

        @Schema(description = "Presigned URL để PUT nội dung file")
        String uploadUrl,

        @Schema(description = "Header Content-Type bắt buộc khi PUT lên uploadUrl")
        String contentType,

        @Schema(description = "Phải bắt đầu PUT trước thời điểm này")
        Instant expiresAt
) {
}
