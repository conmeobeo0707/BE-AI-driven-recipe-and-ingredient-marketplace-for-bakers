package com.manhnv.capstonebakerai.customer.dto.request;

import com.manhnv.capstonebakerai.customer.enums.DietPreference;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Chế độ ăn của Customer.")
public record UpdateCustomerDietRequest(
        @Schema(description = "NONE: ăn mọi món. LACTO_OVO_VEGETARIAN: ăn chay có trứng sữa, chỉ gợi ý món mà mọi "
                + "nguyên liệu đều đã được gắn VEGETARIAN.", example = "LACTO_OVO_VEGETARIAN")
        @NotNull(message = "dietPreference is required")
        DietPreference dietPreference
) {
}
