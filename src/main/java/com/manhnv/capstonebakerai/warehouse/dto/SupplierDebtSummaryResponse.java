package com.manhnv.capstonebakerai.warehouse.dto;

import java.math.BigDecimal;

/**
 * Totals across every supplier. The amounts cover COMPLETED stock-in notes only, the same rule as
 * ManagerDashboardRepository.findSupplierDebts, so debtAmount matches totalSupplierDebt of the cash-flow dashboard.
 */
public record SupplierDebtSummaryResponse(
        long supplierCount,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal debtAmount
) {}
