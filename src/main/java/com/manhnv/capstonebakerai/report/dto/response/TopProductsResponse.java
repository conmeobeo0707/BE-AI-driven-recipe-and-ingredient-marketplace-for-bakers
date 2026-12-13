package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record TopProductsResponse(LocalDate from, LocalDate to, List<Item> items) {
    public record Item(
            UUID productId,
            String name,
            String categoryName,
            String imageUrl,
            long orderCount,
            BigDecimal baseQuantity,   // quantity sold, converted to the product's base unit
            String baseUnitName,
            BigDecimal revenue         // before order-level discounts and vouchers
    ) {
    }
}
