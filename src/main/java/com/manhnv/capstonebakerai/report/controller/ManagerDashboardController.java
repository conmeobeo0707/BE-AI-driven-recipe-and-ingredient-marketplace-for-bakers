package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.CashFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.DiscountReportResponse;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.OrderIssuesResponse;
import com.manhnv.capstonebakerai.report.dto.response.TopProductsResponse;
import com.manhnv.capstonebakerai.report.service.ManagerDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;

@RestController
@RequestMapping("/api/v1/staff/reports")
@RequiredArgsConstructor
@PreAuthorize("hasRole('MANAGER')")
@Tag(name = "ManagerDashboardController", description = "Số liệu cho dashboard MANAGER. Chỉ MANAGER được gọi.")
public class ManagerDashboardController {

    private final ManagerDashboardService service;

    /**
     * Runs before every endpoint here. @PreAuthorize has no effect until the project turns on
     * @EnableMethodSecurity; once it does, this check can be removed.
     */
    @ModelAttribute
    void requireManager() {
        if (!SecurityUtils.hasAnyRole("MANAGER")) {
            throw new AccessDeniedException("Only a manager can read these reports");
        }
    }

    @GetMapping("/top-products")
    @Operation(
            summary = "Lấy sản phẩm bán chạy theo doanh thu",
            description = """
                    Tính trên đơn NORMAL đã DELIVERED, theo ngày giao hàng. from, to là ngày theo giờ Việt Nam, tính cả hai đầu; \
                    bỏ trống thì lấy 30 ngày gần nhất. from sau to trả 400. limit từ 1 đến 50, mặc định 10.
                    - revenue: tổng tiền hàng trước giảm giá cấp đơn và voucher, nên có thể lớn hơn doanh thu thuần.
                    - baseQuantity: số lượng đã đổi về đơn vị gốc (baseUnitName). Không cộng giữa các sản phẩm khác nhau.
                    - categoryName, imageUrl, baseUnitName có thể null.
                    """
    )
    public ApiResponse<TopProductsResponse> getTopProducts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "10") @Min(1) @Max(DashboardThresholds.TOP_PRODUCT_MAX_LIMIT) int limit) {
        return ApiResponse.success(service.getTopProducts(from, to, limit));
    }

    @GetMapping("/inventory-health")
    @Operation(
            summary = "Lấy tình trạng tồn kho",
            description = """
                    Snapshot tại thời điểm gọi. Giá trị tính theo giá nhập của từng lô còn hàng.
                    - lowStockCount: sản phẩm có tồn không vượt mức tối thiểu (không gồm combo và sản phẩm ngừng kinh doanh).
                    - stockValue: tổng vốn tồn, gồm cả hàng đã hết hạn chưa hủy.
                    - expiredValue: vốn của lô đã hết hạn. expiringValue: vốn của lô hết hạn từ hôm nay đến 30 ngày tới.
                    - slowItems: tối đa 20 sản phẩm còn tồn nhưng không xuất bán trong 30 ngày, xếp theo vốn tồn giảm dần. \
                    Gồm cả hàng mới nhập chưa bán. lastSoldAt = null là chưa từng bán; nearestExpiry có thể null.
                    """
    )
    public ApiResponse<InventoryHealthResponse> getInventoryHealth() {
        return ApiResponse.success(service.getInventoryHealth());
    }

    @GetMapping("/discounts")
    @Operation(
            summary = "Lấy báo cáo giảm giá",
            description = """
                    Tính trên đơn NORMAL đã DELIVERED, theo ngày giao hàng. from, to là ngày theo giờ Việt Nam, tính cả hai đầu; \
                    bỏ trống thì lấy 30 ngày gần nhất. from sau to trả 400.
                    - vouchers: số đơn, tiền giảm và doanh thu thuần của các đơn dùng từng voucher. \
                    Không chứng minh voucher tạo ra đơn; khách có thể vẫn mua khi không có voucher.
                    - manual: giảm giá tay theo người tạo đơn (STAFF, MANAGER), gồm cả người không giảm đơn nào. \
                    discountRate là % trên tổng tiền hàng, null khi tổng tiền hàng bằng 0.
                    """
    )
    public ApiResponse<DiscountReportResponse> getDiscounts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getDiscounts(from, to));
    }

    @GetMapping("/order-issues")
    @Operation(
            summary = "Lấy tỷ lệ đơn hủy, hoàn và khiếu nại",
            description = """
                    Lấy đơn NORMAL tạo trong kỳ rồi xem trạng thái hiện tại, nên kỳ gần nhất có thể thấp vì đơn còn đang giao. \
                    from, to là ngày theo giờ Việt Nam; bỏ trống thì lấy 30 ngày gần nhất.
                    - cancelled: gồm cả đơn PayOS bị hủy khi chưa thanh toán.
                    - failureRate: (cancelled + returned) / createdOrders, đơn vị %; null khi không có đơn.
                    - returnedShippingFee: tổng phí ship của các đơn bị hoàn; báo cáo tài chính chưa tính khoản này.
                    - requests: yêu cầu hỗ trợ tạo trong kỳ, theo reason và cause. cause chỉ có khi đã tạo đơn giao bù. \
                    open là số yêu cầu chưa xong. medianHours là thời gian xử lý trung vị, null khi chưa có yêu cầu nào xong.
                    """
    )
    public ApiResponse<OrderIssuesResponse> getOrderIssues(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getOrderIssues(from, to));
    }

    @GetMapping("/cash-flow")
    @Operation(
            summary = "Lấy dòng tiền theo tháng và nợ nhà cung cấp",
            description = """
                    from, to dạng yyyy-MM, tính cả hai đầu; bỏ trống thì lấy 6 tháng gần nhất. Tối đa 36 tháng, \
                    dài hơn hoặc from sau to trả 400. months có đủ mọi tháng, tháng trống trả 0.
                    - cashIn: tổng phiếu thu, gồm cả phí ship khách trả. Đơn COD được ghi nhận ngay khi giao xong.
                    - expenses: tổng phiếu chi đang hiệu lực, gồm cả phiếu hoàn tiền. supplierPayments: tiền đã trả nhà cung cấp.
                    - net = cashIn - expenses - supplierPayments.
                    - supplierDebts: nợ hiện tại, không theo kỳ, chỉ tính phiếu nhập đã hoàn tất. \
                    Hệ thống không lưu ngày đến hạn, nên chỉ có ngày nhập cũ nhất còn nợ.
                    """
    )
    public ApiResponse<CashFlowResponse> getCashFlow(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth from,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth to) {
        return ApiResponse.success(service.getCashFlow(from, to));
    }
}
