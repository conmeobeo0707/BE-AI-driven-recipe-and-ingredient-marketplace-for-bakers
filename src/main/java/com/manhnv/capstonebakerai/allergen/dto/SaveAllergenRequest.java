package com.manhnv.capstonebakerai.allergen.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Dữ liệu tạo hoặc thay thế thông tin chất gây dị ứng.")
public record SaveAllergenRequest(
        @Schema(description = "Tên chất gây dị ứng, bắt buộc, tối đa 100 ký tự và không được trùng", example = "Gluten", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank
        @Size(max = 100)
        String name,

        @Schema(description = "Mô tả tùy chọn; null hoặc chuỗi trắng được lưu thành null", example = "Có trong bột mì, lúa mạch, yến mạch", nullable = true)
        @Size(max = 255)
        String description
) {
}
