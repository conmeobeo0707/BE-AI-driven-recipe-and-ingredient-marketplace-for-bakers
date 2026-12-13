package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;
import com.manhnv.capstonebakerai.report.service.StaffDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staff/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('STAFF', 'MANAGER')")
@Tag(name = "StaffDashboardController", description = "Số liệu cho dashboard STAFF. STAFF và MANAGER được gọi.")
public class StaffDashboardController {

    private final StaffDashboardService service;

    @GetMapping("/work-queue")
    @Operation(
            summary = "Lấy số việc đang chờ xử lý",
            description = """
                    Snapshot tại thời điểm gọi. Luôn trả đủ 9 key theo thứ tự dưới đây, không có việc thì count = 0.
                    scope = SHARED: việc chung, ai cũng nhận được. scope = MINE: chỉ đếm việc của người đang đăng nhập.
                    - ORDER_CONFIRM: đơn PENDING (không gồm AWAITING_PAYMENT; có gồm đơn giao bù).
                    - ORDER_SHIP: đơn CONFIRMED hoặc READY_TO_SHIP.
                    - SHIPMENT_ISSUE: vận đơn FAILED, LOST hoặc RETURNING.
                    - QUOTE_CLAIM: yêu cầu đặt sỉ chưa ai nhận.
                    - QUOTE_HANDLE (MINE): yêu cầu đặt sỉ tôi đang xử lý.
                    - STOCKTAKE_COUNT (MINE): phiếu kiểm kho giao cho tôi, chưa nộp số đếm (gồm phiếu bị trả lại).
                    - DISPOSAL_START: phiếu hủy hàng đã duyệt, chưa ai bắt đầu.
                    - DISPOSAL_FINISH (MINE): phiếu hủy hàng tôi đã bắt đầu, chưa hoàn tất.
                    - STOCK_IN_COMPLETE: phiếu nhập chờ hoàn tất.
                    """
    )
    public ApiResponse<StaffWorkQueueResponse> getWorkQueue() {
        return ApiResponse.success(service.getWorkQueue(SecurityUtils.getCurrentUserId()));
    }
}
