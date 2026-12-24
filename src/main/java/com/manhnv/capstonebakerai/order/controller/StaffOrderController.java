package com.manhnv.capstonebakerai.order.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.order.dto.request.CancelOrderRequest;
import com.manhnv.capstonebakerai.order.dto.request.QuoteShippingRatesRequest;
import com.manhnv.capstonebakerai.order.dto.request.StaffCreateOrderRequest;
import com.manhnv.capstonebakerai.order.dto.request.UpdateOrderStatusRequest;
import com.manhnv.capstonebakerai.order.dto.response.OrderHistoryStaffResponse;
import com.manhnv.capstonebakerai.order.dto.response.OrderResponse;
import com.manhnv.capstonebakerai.order.dto.response.OrderStatusSummaryResponse;
import com.manhnv.capstonebakerai.order.dto.response.OrderSummaryResponse;
import com.manhnv.capstonebakerai.order.dto.response.RevenueReportResponse;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.enums.PaymentMethod;
import com.manhnv.capstonebakerai.order.enums.RevenuePeriodType;
import com.manhnv.capstonebakerai.order.service.OrderService;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import com.manhnv.capstonebakerai.common.helper.PageRequests;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/staff/orders")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('MANAGER', 'STAFF')")
@Tag(name = "Đơn hàng của Staff, Manager", description = "Yêu cầu quyền MANAGER, STAFF")
public class StaffOrderController {

    private static final String DEFAULT_ORDER_SORT = "createdAt,desc";
    private static final String ORDER_SORT_PATTERN = "createdAt,(asc|desc)";

    private final OrderService service;

    @Operation(summary = "Tạo đơn hàng cho khách", description = "Với requestQuoteId, gửi priceToken từ bản xem trước và giữ nguyên các dòng của Quote. Đơn tạo thành công sẽ liên kết với Quote.")
    @PostMapping
    public ResponseEntity<ApiResponse<OrderResponse>> create(@Valid @RequestBody StaffCreateOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                service.createByStaff(SecurityUtils.getCurrentUserId(), isManager(), request)));
    }

    @PostMapping("/quote-shipping-rates")
    public ApiResponse<List<ShippingRateResponse>> quoteShippingRates(@Valid @RequestBody QuoteShippingRatesRequest request) {
        return ApiResponse.success(service.previewQuoteShippingRates(SecurityUtils.getCurrentUserId(), isManager(), request));
    }

    private boolean isManager() {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_MANAGER"));
    }

    @Operation(summary = "API lấy tất cả đơn hàng", description = "Có thể filter theo status(cho phép null -> lấy tất cả),  và paymentMethod(cho phép null -> lấy tất cả) và có phân trang(mặc định page là 0 và size là 20). sort=createdAt,asc để lấy đơn cũ nhất trước")
    @GetMapping
    public ResponseEntity<ApiResponse<Page<OrderSummaryResponse>>> getAll(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) PaymentMethod paymentMethod,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Chỉ nhận createdAt,asc hoặc createdAt,desc. Mặc định createdAt,desc (mới nhất trước).",
                    example = "createdAt,asc")
            @RequestParam(defaultValue = DEFAULT_ORDER_SORT) @Pattern(regexp = ORDER_SORT_PATTERN) String sort) {
        var direction = sort.endsWith(",asc") ? Sort.Direction.ASC : Sort.Direction.DESC;
        var pageable = PageRequests.of(page, size, Sort.by(direction, "createdAt"));
        return ResponseEntity.ok(ApiResponse.success(service.getAllForStaff(status, paymentMethod, pageable)));
    }

    @Operation(summary = "API lấy doanh thu", description = "type gồm DAY, WEEK, MONTH và from, to cho phép null -> theo ngày thì FE có thể truyền null, còn theo Week hoặc month thì FE truyền tham số vào")
    @GetMapping("/revenue")
    public ResponseEntity<ApiResponse<RevenueReportResponse>> revenue(
            @RequestParam RevenuePeriodType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end.minusDays(29);
        return ResponseEntity.ok(ApiResponse.success(service.getRevenueReport(type, start, end)));
    }

    @Operation(summary = "API lấy thống kê trạng thái đơn hàng", description = "Snapshot toàn bộ dữ liệu hiện tại, không filter theo thời gian")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "Thống kê trạng thái đơn hàng",
            content = @Content(
                    mediaType = "application/json",
                    examples = @ExampleObject(
                            name = "OrderStatusSummaryExample",
                            value = """
                                    {
                                      "success": true,
                                      "message": null,
                                      "data": {
                                        "totalOrders": 134,
                                        "pendingApproval": 8,
                                        "shipping": 15,
                                        "completed": 102
                                      }
                                    }
                                    """
                    )
            )
    )
    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<OrderStatusSummaryResponse>> summary() {
        return ResponseEntity.ok(ApiResponse.success(service.getStatusSummaryForStaff()));
    }

    @Operation(summary = "Lấy chi tiết đơn hàng")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<OrderResponse>> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.getForStaff(id)));
    }

    @Operation(summary = "Staff, Manager chỉnh sửa trạng thái đơn hàng. ", description = "Staff có thể chỉnh sửa từ PENDING -> CONFIRMED")
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<OrderResponse>> updateStatus(
            @PathVariable UUID id, @Valid @RequestBody UpdateOrderStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.updateStatus(id, request.status())));
    }

    @Operation(summary = "Staff, Manager cancel đơn hàng. ", description = "Staff có thể  cancel khi PENDING, CONFIRMED, READY_TO_SHIP")
    @PatchMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<OrderResponse>> cancel(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) CancelOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.cancelByStaff(id, request)));
    }

    @Operation(summary = "API xem lịch sử đơn hàng (staff)", description = "Có thêm actorId của người thực hiện")
    @GetMapping("/{id}/history")
    public ResponseEntity<ApiResponse<List<OrderHistoryStaffResponse>>> history(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.getOrderHistoryForStaff(id)));
    }
}
