package com.manhnv.capstonebakerai.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ApproveCatalogItemRequest {
    @Schema(nullable = true, description = "Tên mới khi duyệt; bỏ trống để giữ tên AI tạo", example = "Bột mì số 8")
    @Size(max = 150)
    private String name;
}
