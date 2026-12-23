package com.manhnv.capstonebakerai.product.dtos;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import tools.jackson.databind.annotation.JsonSerialize;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
public record UnitPriceHistoryResponse(UUID unitHistoryId, UUID unitId, UUID updatedBy,
                                       BigDecimal sellingPrice, @JsonSerialize(converter = VnTime.UtcToVn.class) LocalDateTime createdAt) { }
