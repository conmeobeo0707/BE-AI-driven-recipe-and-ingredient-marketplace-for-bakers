package com.manhnv.capstonebakerai.support.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectSupportRequest(
        @NotBlank(message = "Vui lòng nhập lý do từ chối")
        @Size(max = 500)
        String reason
) {}
