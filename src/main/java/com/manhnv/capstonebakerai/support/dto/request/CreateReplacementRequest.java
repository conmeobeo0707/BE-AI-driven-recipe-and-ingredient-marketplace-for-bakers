package com.manhnv.capstonebakerai.support.dto.request;

import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateReplacementRequest(@NotNull ReplacementCause cause, @NotBlank String rateId) {}

