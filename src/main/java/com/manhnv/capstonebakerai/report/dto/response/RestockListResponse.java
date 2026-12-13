package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RestockListResponse(List<Item> items) {
    public record Item(
            UUID productId,
            String name,
            String unitName,
            BigDecimal stock,
            BigDecimal minStock,
            BigDecimal dailySales,
            BigDecimal daysLeft        // null = no sales in the window
    ) {
    }
}
