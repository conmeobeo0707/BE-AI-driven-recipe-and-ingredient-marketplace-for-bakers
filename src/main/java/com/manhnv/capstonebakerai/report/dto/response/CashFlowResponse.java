package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

public record CashFlowResponse(
        YearMonth from,
        YearMonth to,
        List<Month> months,
        BigDecimal totalSupplierDebt,
        List<SupplierDebt> supplierDebts
) {
    public record Month(
            YearMonth month,
            BigDecimal cashIn,
            BigDecimal expenses,
            BigDecimal supplierPayments,
            BigDecimal net
    ) {
    }

    public record SupplierDebt(UUID supplierId, String name, BigDecimal debt, LocalDate oldestReceiptDate) {
    }
}
