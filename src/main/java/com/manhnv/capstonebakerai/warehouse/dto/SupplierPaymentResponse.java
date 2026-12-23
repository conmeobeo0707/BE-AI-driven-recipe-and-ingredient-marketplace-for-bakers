package com.manhnv.capstonebakerai.warehouse.dto;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import tools.jackson.databind.annotation.JsonSerialize;

import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record SupplierPaymentResponse(UUID id, String code, UUID supplierId,
        BigDecimal amount, @JsonSerialize(converter = VnTime.UtcToVn.class) LocalDateTime createdAt, UserSummaryResponse createdBy) { }
