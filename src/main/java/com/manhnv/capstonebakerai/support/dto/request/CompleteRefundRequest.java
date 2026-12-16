package com.manhnv.capstonebakerai.support.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CompleteRefundRequest(
        @NotBlank(message = "Vui lòng tải ảnh giao dịch chuyển khoản")
        @Size(max = 500)
        String proofImageUrl
){
}
