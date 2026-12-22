package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.manhnv.capstonebakerai.videoextraction.enums.EvidenceChannel;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceField;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceType;
import com.manhnv.capstonebakerai.videoextraction.enums.QualityWarningType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** How reliable an extracted recipe is. Also the JSON stored in the job's quality column. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"summary", "warnings", "sources"})
@Schema(description = "Độ tin cậy của recipe tóm tắt từ video, ghi nhận lúc AI tạo recipe. Field null không được trả về.")
public record RecipeQualityResponse(
        @Schema(nullable = true, description = "Không có với recipe tạo trước khi có tính năng này") Summary summary,
        @Schema(description = "Những chỗ nên kiểm tra lại; rỗng khi không có") List<Warning> warnings,
        @Schema(nullable = true, description = "Nguồn của từng thông tin; chỉ có ở API /quality và preview")
        List<Source> sources
) {

    /** For a recipe that has no recorded quality. */
    public static RecipeQualityResponse none() {
        return new RecipeQualityResponse(null, List.of(), List.of());
    }

    public RecipeQualityResponse withoutSources() {
        return new RecipeQualityResponse(summary, warnings, null);
    }

    /** Replaces ingredient keys (i1, i2...) with the ids of the saved recipe ingredients. */
    public RecipeQualityResponse withIngredientIds(Map<String, UUID> idsByKey) {
        return new RecipeQualityResponse(summary,
                warnings.stream().map(item -> item.ingredientKey() == null ? item
                        : new Warning(item.type(), null, idsByKey.get(item.ingredientKey()), item.steps(),
                        item.message())).toList(),
                sources == null ? null : sources.stream().map(item -> item.ingredientKey() == null ? item
                        : new Source(item.field(), null, idsByKey.get(item.ingredientKey()), item.step(),
                        item.source(), item.channels(), item.from(), item.to(), item.evidence())).toList());
    }

    @Schema(description = "Đếm lượng nguyên liệu, lượng từng bước (nguyên liệu dùng ở nhiều bước), nội dung và "
            + "thời gian từng bước, khẩu phần. Số do hệ thống tự cộng không được đếm")
    public record Summary(int fromVideo, int estimated, int missing) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"type", "ingredientKey", "recipeIngredientId", "steps", "message"})
    public record Warning(
            QualityWarningType type,
            @Schema(nullable = true, description = "Chỉ có ở preview", example = "i2") String ingredientKey,
            @Schema(nullable = true, description = "Khi cảnh báo thuộc một nguyên liệu") UUID recipeIngredientId,
            @Schema(nullable = true, description = "Số thứ tự các bước liên quan") List<Integer> steps,
            @Schema(example = "Đường: video nói tổng 100 g nhưng các bước cộng lại 120 g. Đã lưu 100 g.") String message
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"field", "ingredientKey", "recipeIngredientId", "step", "source", "channels", "from", "to",
            "evidence"})
    public record Source(
            QualitySourceField field,
            @Schema(nullable = true, description = "Chỉ có ở preview", example = "i2") String ingredientKey,
            @Schema(nullable = true) UUID recipeIngredientId,
            @Schema(nullable = true, description = "Số thứ tự bước") Integer step,
            QualitySourceType source,
            @Schema(nullable = true, description = "Chỉ với STEP_INSTRUCTION") List<EvidenceChannel> channels,
            @Schema(nullable = true, description = "Chỉ với STEP_INSTRUCTION, mm:ss", example = "05:55") String from,
            @Schema(nullable = true, description = "Chỉ với STEP_INSTRUCTION, mm:ss", example = "07:44") String to,
            @Schema(nullable = true, description = "Các field khác STEP_INSTRUCTION: tối đa 2, mỗi kênh một mục")
            List<Evidence> evidence
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Do AI ghi nhận, mốc thời gian chỉ để tham khảo")
    public record Evidence(
            EvidenceChannel channel,
            @Schema(description = "mm:ss", example = "05:55") String at,
            @Schema(nullable = true, example = "100 g đường") String text
    ) {
    }
}
