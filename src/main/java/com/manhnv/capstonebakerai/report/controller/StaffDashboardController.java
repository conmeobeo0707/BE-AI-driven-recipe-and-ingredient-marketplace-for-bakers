package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.ExpirySummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.OrderFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.ProcessingTimeResponse;
import com.manhnv.capstonebakerai.report.dto.response.RestockListResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;
import com.manhnv.capstonebakerai.report.service.StaffDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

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

    @GetMapping("/expiry-summary")
    @Operation(
            summary = "Đếm lô hàng theo hạn dùng",
            description = """
                    Snapshot tại thời điểm gọi. Đếm số lô còn hàng, không cộng số lượng vì mỗi sản phẩm có đơn vị khác nhau.
                    - expiredWithoutDisposal: lô đã hết hạn nhưng chưa có phiếu hủy. expiredPendingDisposal: đã có phiếu hủy đang chờ.
                    - upcoming: 3 nhóm không chồng nhau, còn fromDay đến toDay ngày (tính cả hai đầu, 0 là hôm nay). \
                    FE lấy nhãn từ fromDay, toDay, không viết sẵn số ngày.
                    Không gồm lô không có hạn dùng.
                    """
    )
    public ApiResponse<ExpirySummaryResponse> getExpirySummary() {
        return ApiResponse.success(service.getExpirySummary());
    }

    @GetMapping("/restock-list")
    @Operation(
            summary = "Lấy danh sách hàng cần nhập thêm",
            description = """
                    Gồm sản phẩm có tồn không vượt mức tối thiểu, hoặc chỉ còn đủ bán trong 7 ngày. \
                    Không gồm combo và sản phẩm ngừng kinh doanh. limit từ 1 đến 50, mặc định 10.
                    - Mọi số lượng tính theo đơn vị gốc (unitName, có thể null).
                    - dailySales: lượng xuất bán trung bình mỗi ngày trong 30 ngày, gồm cả bán trong combo.
                    - daysLeft: tồn kho còn đủ bán bao nhiêu ngày; null khi 30 ngày qua không bán.
                    Xếp theo daysLeft tăng dần, sản phẩm không có daysLeft ở cuối.
                    """
    )
    public ApiResponse<RestockListResponse> getRestockList(
            @RequestParam(defaultValue = "10") @Min(1) @Max(DashboardThresholds.RESTOCK_MAX_LIMIT) int limit) {
        return ApiResponse.success(service.getRestockList(limit));
    }

    @GetMapping("/order-flow")
    @Operation(
            summary = "Lấy số đơn vào và số đơn được xác nhận mỗi ngày",
            description = """
                    from, to là ngày theo giờ Việt Nam, tính cả hai đầu; bỏ trống thì lấy 14 ngày gần nhất. \
                    points có đủ mọi ngày, ngày trống trả 0. Tối đa 366 ngày, dài hơn hoặc from sau to trả 400.
                    - incoming: đơn bắt đầu chờ xác nhận. Đơn PayOS chỉ được tính sau khi khách thanh toán. Gồm cả đơn giao bù.
                    - confirmed: đơn được xác nhận trong ngày, không nhất thiết là đơn vào cùng ngày.
                    """
    )
    public ApiResponse<OrderFlowResponse> getOrderFlow(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getOrderFlow(from, to));
    }

    @GetMapping("/processing-time")
    @Operation(
            summary = "Lấy thời gian trung vị của từng bước xử lý đơn",
            description = """
                    Tính trên các bước hoàn thành trong kỳ. from, to là ngày theo giờ Việt Nam; bỏ trống thì lấy 30 ngày gần nhất. \
                    steps luôn đủ 3 phần tử theo thứ tự dưới đây.
                    - CONFIRM: từ lúc chờ xác nhận đến lúc xác nhận.
                    - PREPARE: từ lúc xác nhận đến lúc bắt đầu giao, gồm cả thời gian chờ bên vận chuyển tới lấy.
                    - DELIVERY: từ lúc bắt đầu giao đến lúc giao xong.
                    medianMinutes là null khi không có đơn nào. Dữ liệu cũ ghi lẫn giờ UTC và giờ Việt Nam có thể làm số này lệch.
                    """
    )
    public ApiResponse<ProcessingTimeResponse> getProcessingTime(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getProcessingTime(from, to));
    }
}
