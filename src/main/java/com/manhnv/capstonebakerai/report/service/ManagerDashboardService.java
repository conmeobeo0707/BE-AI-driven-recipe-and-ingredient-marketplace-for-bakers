package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.TopProductsResponse;

import java.time.LocalDate;

public interface ManagerDashboardService {
    TopProductsResponse getTopProducts(LocalDate from, LocalDate to, int limit);

    InventoryHealthResponse getInventoryHealth();
}
