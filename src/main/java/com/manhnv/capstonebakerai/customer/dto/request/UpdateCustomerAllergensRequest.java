package com.manhnv.capstonebakerai.customer.dto.request;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

@Schema(description = "Thay toàn bộ danh sách chất gây dị ứng của Customer.")
public record UpdateCustomerAllergensRequest(
        @ArraySchema(arraySchema = @Schema(description = "UUID các chất gây dị ứng Customer bị dị ứng. Mảng rỗng xóa toàn bộ lựa chọn; tối đa 20 chất. Chất mới thêm phải tồn tại và đang active; chất đã chọn từ trước vẫn được giữ dù Admin đã tắt.", example = "[\"5b0f6c1e-2f43-4c1a-9d7e-8a3b7c6d5e4f\"]"), schema = @Schema(type = "string", format = "uuid"))
        @NotNull(message = "allergenIds is required")
        @Size(max = 20, message = "allergenIds must contain at most 20 items")
        Set<UUID> allergenIds
) {
}
