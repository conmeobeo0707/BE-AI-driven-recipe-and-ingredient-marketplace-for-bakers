package com.manhnv.capstonebakerai.catalog.dto.request;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;


@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IngredientRequest {
    @NotNull(message = "name is required")
    private String name;
    @Schema(description = "Tên gọi khác, chỉ dùng khi tạo mới; sửa alias qua /api/v1/ingredients/{id}/aliases")
    @Valid
    @Size(max = 20)
    private List<SaveIngredientAliasRequest> aliases;

    @Schema(description = "UUID các chất gây dị ứng nguyên liệu chứa (từ GET /api/v1/allergens). "
            + "null: giữ nguyên; []: xóa hết. Chất mới gắn phải đang active.")
    @Size(max = 20)
    private Set<UUID> allergenIds;

    @Schema(description = "Ăn chay (có trứng sữa): VEGETARIAN, NON_VEGETARIAN (thịt, cá, hải sản, gelatin, mỡ heo, "
            + "nước mắm...) hoặc UNKNOWN. null: khi tạo là UNKNOWN, khi sửa thì giữ nguyên.",
            nullable = true, example = "VEGETARIAN")
    private VegetarianStatus vegetarianStatus;

    // Without vegetarianStatus: UNKNOWN on create, kept on update.
    public IngredientRequest(String name, List<SaveIngredientAliasRequest> aliases, Set<UUID> allergenIds) {
        this(name, aliases, allergenIds, null);
    }
}
