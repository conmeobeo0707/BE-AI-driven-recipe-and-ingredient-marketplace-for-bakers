package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.TopProductsResponse;
import com.manhnv.capstonebakerai.report.service.ManagerDashboardService;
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
@RequestMapping("/api/v1/staff/reports")
@RequiredArgsConstructor
@PreAuthorize("hasRole('MANAGER')")
@Tag(name = "ManagerDashboardController", description = "Số liệu cho dashboard MANAGER. Chỉ MANAGER được gọi.")
public class ManagerDashboardController {

    private final ManagerDashboardService service;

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
}
