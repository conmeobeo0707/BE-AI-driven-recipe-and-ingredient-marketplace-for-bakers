package com.manhnv.capstonebakerai.customer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Thay các thông tin hồ sơ Customer. Các field nullable được đặt null nếu bị bỏ khỏi body.")
public record AdminUpdateCustomerRequest(
        @Schema(description = "Tên đầy đủ, bắt buộc", example = "Nguyen Van An", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank
        @Size(max = 100)
        String fullName,

        @Schema(description = "Số điện thoại Việt Nam (0 hoặc +84 + 9–10 chữ số); null để xóa", example = "0901234567", nullable = true)
        @Size(max = 20)
        @Pattern(regexp = "^$|^(0|\\+84)\\d{9,10}$", message = "Invalid phone number")
        String phone,

        @Schema(description = "Địa chỉ; null để xóa", example = "Ho Chi Minh City", nullable = true)
        @Size(max = 255)
        String address,

        @Schema(description = "Ngày sinh dạng chuỗi; null để xóa", example = "2002-05-21", nullable = true)
        @Size(max = 10)
        String dateOfBirth,

        @Schema(description = "Giới tính dạng chuỗi; null để xóa", example = "FEMALE", nullable = true)
        @Size(max = 20)
        String gender
) {
}
