package com.manhnv.capstonebakerai.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MeasurementUnitRequest {
    @NotNull(message = "name is required")
    @Schema(example = "g")
    private String name;
    @Schema(description = "Tên gọi khác, chỉ dùng khi tạo mới; sửa alias qua /api/v1/units/{id}/aliases")
    @Valid
    @Size(max = 20)
    private List<SaveMeasurementUnitAliasRequest> aliases;
}
