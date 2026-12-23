package com.manhnv.capstonebakerai.media.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateVideoUploadRequest(
        @Schema(description = "Tên file gốc", example = "banh-mi.mp4")
        @NotBlank(message = "fileName là bắt buộc")
        String fileName,

        @Schema(description = "MIME type của file, có thể để trống nếu trình duyệt không xác định được", example = "video/mp4")
        String contentType,

        @Schema(description = "Dung lượng chính xác của file, tính bằng byte", example = "52428800")
        @NotNull(message = "size là bắt buộc")
        Long size
) {
}
