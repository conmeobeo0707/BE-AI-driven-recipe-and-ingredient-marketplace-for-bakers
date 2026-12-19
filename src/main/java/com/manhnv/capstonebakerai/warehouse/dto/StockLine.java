package com.manhnv.capstonebakerai.warehouse.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record StockLine(UUID productId, UUID productUnitId, int quantity,
        BigDecimal expiryDiscountBaseQuantity, LocalDate expiryDiscountUntil) {
    public StockLine(UUID productId, UUID productUnitId, int quantity) {
        this(productId, productUnitId, quantity, null, null);
    }

    public boolean requiresExpiryStock() {
        return expiryDiscountBaseQuantity != null && expiryDiscountBaseQuantity.signum() > 0;
    }
}
