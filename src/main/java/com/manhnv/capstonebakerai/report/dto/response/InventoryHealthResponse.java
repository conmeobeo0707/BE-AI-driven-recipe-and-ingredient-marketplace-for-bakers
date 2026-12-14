package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record InventoryHealthResponse(
        long lowStockCount,
        BigDecimal stockValue,
        BigDecimal expiredValue,
        BigDecimal expiringValue,
        List<SlowItem> slowItems
) {
    public record SlowItem(
            UUID productId,
            String name,
            BigDecimal quantity,
            BigDecimal stockValue,
            LocalDate nearestExpiry,
            LocalDate lastSoldAt       // null = never sold
    ) {
    }
}
