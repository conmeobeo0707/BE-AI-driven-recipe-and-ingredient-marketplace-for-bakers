package com.manhnv.capstonebakerai.media.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record CompleteVideoUploadRequest(
        @Schema(description = "uploadId nhận từ /api/v1/media/videos/presign")
        @NotBlank(message = "uploadId là bắt buộc")
        String uploadId
) {
}
