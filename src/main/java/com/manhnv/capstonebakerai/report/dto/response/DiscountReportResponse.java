package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DiscountReportResponse(LocalDate from, LocalDate to, List<VoucherDiscount> vouchers, List<StaffDiscount> manual) {
    public record VoucherDiscount(String code, long orderCount, BigDecimal discount, BigDecimal revenue) {
    }

    public record StaffDiscount(
            UUID userId,
            String fullName,
            long orderCount,
            long discountedOrders,
            BigDecimal discount,
            BigDecimal discountRate    // percent of the goods value, null when that value is 0
    ) {
    }
}
