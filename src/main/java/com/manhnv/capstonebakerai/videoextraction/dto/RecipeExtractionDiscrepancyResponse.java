package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyCause;
import com.manhnv.capstonebakerai.videoextraction.enums.ExtractionDiscrepancyType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"id", "type", "cause", "targetKey", "recipeIngredientId", "statedValue", "computedValue",
        "evidence", "message"})
public record RecipeExtractionDiscrepancyResponse(
        @Schema(nullable = true, description = "null ở preview vì chưa lưu") UUID id,
        ExtractionDiscrepancyType type,
        @Schema(nullable = true, description = "VIDEO_INCONSISTENT: video tự đưa số không khớp; "
                + "AI_ESTIMATE: có số AI ước lượng/quy đổi; null với MISSING_DATA") ExtractionDiscrepancyCause cause,
        @Schema(nullable = true, description = "key nguyên liệu (i1, i2...) khi sai lệch thuộc một nguyên liệu",
                example = "i1") String targetKey,
        @Schema(nullable = true, description = "recipe_ingredient tương ứng; null ở preview, "
                + "hoặc khi nguyên liệu đã bị xoá/sửa lại") UUID recipeIngredientId,
        @Schema(nullable = true, description = "Số video/AI khai báo (tổng nguyên liệu hoặc số phút)") BigDecimal statedValue,
        @Schema(nullable = true, description = "Số cộng lại từ các bước") BigDecimal computedValue,
        @Schema(nullable = true, description = "Mốc mm:ss và lời nói/chữ trong video",
                example = "Tổng: 01:25 - 200g bột mì; Bước 2: 02:10 - cho 150g bột") String evidence,
        String message
) {
}
