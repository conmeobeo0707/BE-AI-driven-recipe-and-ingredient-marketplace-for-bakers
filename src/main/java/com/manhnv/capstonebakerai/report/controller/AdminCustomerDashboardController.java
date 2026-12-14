package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.report.dto.response.CustomerActivityResponse;
import com.manhnv.capstonebakerai.report.dto.response.CustomerFunnelResponse;
import com.manhnv.capstonebakerai.report.service.AdminCustomerDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "AdminCustomerDashboardController", description = "Số liệu về khách hàng cho dashboard ADMIN. Chỉ ADMIN được gọi. "
        + "from, to là ngày theo giờ Việt Nam, tính cả hai đầu; bỏ trống thì lấy 30 ngày gần nhất. from sau to trả 400.")
public class AdminCustomerDashboardController {

    private final AdminCustomerDashboardService service;

    @GetMapping("/customer-funnel")
    @Operation(
            summary = "Lấy phễu khách hàng",
            description = """
                    Lấy nhóm khách đăng ký trong kỳ, rồi xem đến nay họ đã đi tới bước nào. Luôn trả đủ 5 bước theo thứ tự dưới đây. \
                    Mỗi bước yêu cầu đã qua mọi bước trước, nên số không bao giờ tăng.
                    - REGISTERED: đã đăng ký. VERIFIED: đã xác minh email.
                    - ENGAGED: đã dùng AI, hoặc xem, lưu, đánh giá công thức.
                    - PURCHASED, REPURCHASED: có từ 1, từ 2 đơn đã giao (không tính đơn giao bù).
                    Khách mới đăng ký cần thời gian để mua, nên kỳ quá gần sẽ cho số thấp.
                    """
    )
    public ApiResponse<CustomerFunnelResponse> getFunnel(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getFunnel(from, to));
    }

    @GetMapping("/customer-activity")
    @Operation(
            summary = "Lấy khách mới và khách hoạt động theo ngày",
            description = """
                    points có đủ mọi ngày trong kỳ, ngày trống trả 0. Tối đa 366 ngày, dài hơn trả 400.
                    - newCustomers: khách đăng ký. totals.newVerifiedCustomers: số khách trong đó đã xác minh email.
                    - activeCustomers: khách không trùng có đăng nhập, làm mới phiên hoặc dùng AI. \
                    Số trong totals đếm không trùng trên cả kỳ, nên không bằng tổng các ngày; cùng cách tính với API ai-usage.
                    """
    )
    public ApiResponse<CustomerActivityResponse> getActivity(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getActivity(from, to));
    }
}
