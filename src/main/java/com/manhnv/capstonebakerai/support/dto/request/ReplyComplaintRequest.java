package com.manhnv.capstonebakerai.support.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReplyComplaintRequest(@NotBlank @Size(max = 1000) String responseText) {}
