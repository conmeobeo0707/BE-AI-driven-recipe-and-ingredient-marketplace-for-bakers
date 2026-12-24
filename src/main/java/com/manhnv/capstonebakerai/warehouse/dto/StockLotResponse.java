package com.manhnv.capstonebakerai.warehouse.dto;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import tools.jackson.databind.annotation.JsonSerialize;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A {@code StockLot} as the inventory lot endpoints return it ({@code lots/search}, {@code expiring-lots},
 * {@code expired-lots}): every field of the lot under its existing name and type, plus {@code productName}.
 * {@code productName} is null only when the lot's product row no longer exists.
 */
public record StockLotResponse(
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

    public static StockLotResponse of(StockLot lot, String productName) {
        return new StockLotResponse(lot.getLotId(), lot.getProductId(), productName, lot.getStockInNoteId(),
                lot.getLotCode(), lot.getInitialQuantity(), lot.getCurrentQuantity(), lot.getUnitCost(),
                lot.getExpiryDate(), lot.getStatus(), lot.getCreatedAt());
    }
}
