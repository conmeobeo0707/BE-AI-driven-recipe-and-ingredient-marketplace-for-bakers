package com.manhnv.capstonebakerai.support.dto.request;

import com.manhnv.capstonebakerai.support.enums.RequestReason;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ComplaintRequest(
        @NotNull RequestReason reason,
        @NotBlank @Size(max = 1000) String description,
        List<@Valid ComplaintItemRequest> items,
        List<@NotBlank String> evidenceUrls) {}
