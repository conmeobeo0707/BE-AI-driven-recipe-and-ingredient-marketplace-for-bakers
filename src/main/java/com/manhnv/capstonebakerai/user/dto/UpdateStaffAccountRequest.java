package com.manhnv.capstonebakerai.user.dto;

import com.manhnv.capstonebakerai.user.enums.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Thông tin Admin được đổi ở tài khoản nhân viên: họ tên, role, số điện thoại. Địa chỉ, ngày sinh, giới tính do nhân viên tự cập nhật trong hồ sơ cá nhân nên không có ở đây và luôn được giữ nguyên.")
public record UpdateStaffAccountRequest(
        @Schema(description = "Tên đầy đủ, bắt buộc", example = "Nguyen Van An", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank
        @Size(max = 100)
        String fullName,

        @Schema(description = "Role: STAFF, MANAGER hoặc BAKER_STAFF", example = "MANAGER", requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"STAFF", "MANAGER", "BAKER_STAFF"})
        @NotNull
        Role role,

        @Schema(description = "Số điện thoại; null để xóa", example = "0901234567", nullable = true)
        @Size(max = 20)
        String phone
) {
}
