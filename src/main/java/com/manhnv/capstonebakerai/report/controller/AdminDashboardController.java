package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.report.dto.response.AdminDashboardSummaryResponse;
import com.manhnv.capstonebakerai.report.service.AdminDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "AdminDashboardController", description = "Số liệu tổng quan cho dashboard ADMIN. Chỉ ADMIN được gọi; cần access token Bearer.")
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    @GetMapping("/summary")
    @Operation(
            summary = "Lấy số liệu tổng quan dashboard admin",
            description = """
                    Snapshot tại thời điểm gọi, không có query param. Mọi field là số nguyên, không null; không có dữ liệu thì trả 0.
                    - customers.total: tổng Customer, mọi trạng thái.
                    - customers.newLast7Days: Customer có User.createdAt trong 7 ngày gần nhất (UTC).
                    - staffAccounts.total: tổng User có role MANAGER, STAFF hoặc BAKER_STAFF, mọi trạng thái (không tính ADMIN, CUSTOMER).
                    - staffAccounts.byRole: luôn có đủ 3 key MANAGER, STAFF, BAKER_STAFF.
                    - recipes.published: số Recipe có status PUBLISHED, đếm trực tiếp từ DB (không qua cache).
                    """
    )
    public ApiResponse<AdminDashboardSummaryResponse> getSummary() {
        return ApiResponse.success(adminDashboardService.getSummary());
    }
}
