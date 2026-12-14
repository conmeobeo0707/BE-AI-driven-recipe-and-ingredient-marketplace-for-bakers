package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.CashFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.DiscountReportResponse;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.OrderIssuesResponse;
import com.manhnv.capstonebakerai.report.dto.response.TopProductsResponse;

import java.time.LocalDate;
import java.time.YearMonth;

public interface ManagerDashboardService {
    TopProductsResponse getTopProducts(LocalDate from, LocalDate to, int limit);

    InventoryHealthResponse getInventoryHealth();

    DiscountReportResponse getDiscounts(LocalDate from, LocalDate to);

    OrderIssuesResponse getOrderIssues(LocalDate from, LocalDate to);

    CashFlowResponse getCashFlow(YearMonth from, YearMonth to);
}
