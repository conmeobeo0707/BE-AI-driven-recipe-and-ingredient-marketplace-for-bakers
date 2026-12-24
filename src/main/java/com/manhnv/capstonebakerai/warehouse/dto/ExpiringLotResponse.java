package com.manhnv.capstonebakerai.warehouse.dto;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import tools.jackson.databind.annotation.JsonSerialize;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A {@code StockLot} as {@code GET /api/warehouse/inventory/expiring-lots} returns it: every field of the lot
 * under its existing name and type, plus {@code productName}. {@code productName} is null only when the lot's
 * product row no longer exists.
 */
public record ExpiringLotResponse(
        UUID lotId,
        UUID productId,
        String productName,
        UUID stockInNoteId,
        String lotCode,
        BigDecimal initialQuantity,
        BigDecimal currentQuantity,
        BigDecimal unitCost,
        LocalDate expiryDate,
        LotStatus status,
        @JsonSerialize(converter = VnTime.UtcToVn.class) LocalDateTime createdAt) {
}
