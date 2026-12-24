package com.manhnv.capstonebakerai.warehouse.dto;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import tools.jackson.databind.annotation.JsonSerialize;

import com.manhnv.capstonebakerai.warehouse.enums.StockTransactionRefType;
import com.manhnv.capstonebakerai.warehouse.enums.StockTransactionType;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record StockTransactionResponse(
        UUID id,
        UUID stockLotId,
        UUID productId,
        StockTransactionType transactionType,
        BigDecimal quantityChange,
        BigDecimal balanceAfter,
        StockTransactionRefType refType,
        UUID refId,
        UUID createdBy,
        @JsonSerialize(converter = VnTime.UtcToVn.class) LocalDateTime createdAt,
        String refCode,
        String createdByName,
        /** Null when the product row no longer exists. */
        String productName,
        /** Null when the stock lot row no longer exists. */
        String lotCode) {
}
