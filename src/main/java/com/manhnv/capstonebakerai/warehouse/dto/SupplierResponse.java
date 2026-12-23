package com.manhnv.capstonebakerai.warehouse.dto;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;
import java.util.UUID;

public record SupplierResponse(UUID supplierId, String supplierName, String phoneNumber,
                               String email, String address, @JsonSerialize(converter = VnTime.UtcToVn.class) LocalDateTime createdAt) { }
