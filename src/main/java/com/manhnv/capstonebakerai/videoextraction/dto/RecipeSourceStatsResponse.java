package com.manhnv.capstonebakerai.videoextraction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"formulaVersion", "key", "budget", "slots", "stated", "estimated", "derived", "missing", "children"})
@Schema(description = """
        Tỉ lệ nguồn thông tin của recipe tóm tắt từ video, dạng cây: recipe → recipeInfo/ingredients/tools/steps → lá.
        Mỗi nút có 4 phần trăm (1 chữ số thập phân, cộng lại đúng 100): stated (video nói, hiện chữ hoặc cho thấy, có bằng chứng),
        estimated (AI ước lượng), derived (hệ thống tự tính), missing (không có).
        Lá: tỉ lệ số ô của từng loại. Nút cha: trung bình có trọng số budget của các con có ít nhất 1 ô.
        Nút không có ô nào thì các phần trăm là null và budget của nó được chia lại cho anh em.""")
public record RecipeSourceStatsResponse(
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "Chỉ có ở gốc: phiên bản công thức tính", nullable = true)
        Integer formulaVersion,
        @Schema(description = "recipe, recipeInfo, ingredients, tools, steps hoặc tên lá (vd title, quantity, duration)")
        String key,
        @Schema(description = "Trọng số đã cấu hình; nhánh bằng tổng các lá")
        BigDecimal budget,
        @Schema(description = "Số ô dữ liệu trong nút")
        int slots,
        @Schema(nullable = true) BigDecimal stated,
        @Schema(nullable = true) BigDecimal estimated,
        @Schema(nullable = true) BigDecimal derived,
        @Schema(nullable = true) BigDecimal missing,
        List<RecipeSourceStatsResponse> children
) {
}
