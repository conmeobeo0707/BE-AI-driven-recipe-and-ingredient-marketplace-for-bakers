package com.manhnv.capstonebakerai.quote.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record RequestQuoteLinePrice(
        UUID productUnitId,
        int quantity,
        BigDecimal requestedBaseQuantity,
        String baseUnitName,
        BigDecimal wholesaleMinBaseQuantity,
        BigDecimal wholesaleDiscountPercent,
        BigDecimal originalUnitPrice,
        BigDecimal unitPrice,
        BigDecimal appliedDiscountPercent,
        int expiryDiscountQuantity,
        BigDecimal expiryDiscountUnitPrice,
        LocalDate expiryDiscountUntil,
        BigDecimal discountAmount,
        BigDecimal lineTotal,
        boolean insufficientStock
) {}
