package com.manhnv.capstonebakerai.recipe.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;
import lombok.*;

import java.math.BigDecimal;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IngredientEmbeddedRequest {
    @NotNull(message = "ingredientId is required")
    private UUID ingredientId;
    @Schema(example = "2")
    @NotNull(message = "quantity is required")
    @Positive(message = "quantity must be greater than 0")
    private BigDecimal quantity;
    @Schema(nullable = true, description = "id đơn vị PUBLISHED từ /api/v1/units; bỏ trống khi không có đơn vị. "
            + "Ở nguyên liệu của từng bước: bỏ trống nghĩa là cùng đơn vị với nguyên liệu của công thức; "
            + "khác đơn vị thì lượng được đổi sang đơn vị của công thức (g/kg/mg/oz/lb với nhau, ml/l/fl oz/muỗng với nhau, "
            + "không đổi g sang ml). Kết quả quá 3 chữ số lẻ (ví dụ 0.5 g sang kg) hoặc không đổi được thì trả 400")
    private UUID unitId;
    @Schema(example = "đập nhuyễn", nullable = true, description = "Ghi chú cho nguyên liệu của công thức; bỏ qua ở nguyên liệu của từng bước")
    private String note;

    public IngredientEmbeddedRequest(UUID ingredientId, BigDecimal quantity) {
        this(ingredientId, quantity, null, null);
    }
}
