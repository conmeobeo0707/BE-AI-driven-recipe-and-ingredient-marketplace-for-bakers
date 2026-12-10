package com.manhnv.capstonebakerai.support.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RefundRequest(
        @NotBlank(message = "Vui lòng chọn ngân hàng")
        @Size(max = 100)
        String bankName,

        @NotBlank(message = "Vui lòng nhập số tài khoản")
        @Pattern(regexp = "^[0-9]{6,20}$", message = "Số tài khoản gồm 6-20 chữ số")
        String accountNumber,

        @NotBlank(message = "Vui lòng nhập tên chủ tài khoản")
        @Size(max = 150)
        String accountHolder
) {
}
