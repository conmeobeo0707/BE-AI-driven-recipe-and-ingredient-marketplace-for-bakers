package com.manhnv.capstonebakerai.support.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.support.dto.request.*;
import com.manhnv.capstonebakerai.support.dto.response.SupportRequestResponse;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.service.SupportRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Hoàn tiền/khiếu nại", description = "Các API hoàn tiền của CUSTOMER và MANAGER")
public class SupportRequestController {

    private final SupportRequestService service;

    @Operation(summary = "Kiểm tra đơn có được yêu cầu hoàn tiền",
            description = "CUSTOMER. true khi đơn của mình đã hủy hoặc hoàn trả, đã thanh toán và chưa có yêu cầu hoàn tiền (trừ yêu cầu bị từ chối). Dùng để ẩn/hiện nút.")
    @GetMapping("/orders/{orderId}/refund-eligibility")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ApiResponse<Boolean>> eligibility(@PathVariable UUID orderId) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.canRequestRefund(userId, orderId)));
    }

    @Operation(summary = "Tạo yêu cầu hoàn tiền",
            description = "CUSTOMER. Gửi ngân hàng, số tài khoản, tên chủ tài khoản. Số tiền hoàn do hệ thống tính.")
    @PostMapping("/orders/{orderId}/refund-requests")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> create(
            @PathVariable UUID orderId, @Valid @RequestBody RefundRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.createRefund(userId, orderId, request)));
    }

    @Operation(summary = "Xem yêu cầu hoàn tiền/khiếu nại của đơn",
            description = "CUSTOMER, chỉ đơn của mình. Gồm trạng thái, lý do từ chối, phản hồi, ảnh chuyển khoản, mã đơn bù.")
    @GetMapping("/orders/{orderId}/support-requests")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ApiResponse<List<SupportRequestResponse>>> getMine(@PathVariable UUID orderId) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.getMyRequests(userId, orderId)));
    }

    @Operation(summary = "Danh sách yêu cầu hoàn tiền/khiếu nại",
            description = "MANAGER. Có phân trang, lọc theo status (không bắt buộc).")
    @GetMapping("/support-requests")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<Page<SupportRequestResponse>>> getAll(
            @RequestParam(required = false) RequestStatus status, Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(service.getAll(status, pageable)));
    }

    @Operation(summary = "Nhận xử lý yêu cầu",
            description = "MANAGER. PENDING sang IN_PROGRESS. Sau đó chỉ người nhận được xử lý.")
    @PatchMapping("/support-requests/{id}/claim")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> claim(@PathVariable UUID id) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.claim(userId, id)));
    }

    @Operation(summary = "Xác nhận đã hoàn tiền",
            description = "MANAGER đã nhận yêu cầu. Chỉ cho loại REFUND, bắt buộc ảnh giao dịch. Tạo phiếu chi REFUND.")
    @PatchMapping("/support-requests/{id}/complete")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> complete(
            @PathVariable UUID id, @Valid @RequestBody CompleteRefundRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.complete(userId, id, request)));
    }

    @Operation(summary = "Từ chối yêu cầu",
            description = "MANAGER đã nhận yêu cầu. Bắt buộc lý do. Áp dụng cho cả hoàn tiền và khiếu nại.")
    @PatchMapping("/support-requests/{id}/reject")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> reject(
            @PathVariable UUID id, @Valid @RequestBody RejectSupportRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.reject(userId, id, request)));
    }

    @Operation(summary = "Tạo khiếu nại",
            description = "CUSTOMER. reason = LATE_DELIVERY (cần mô tả) hoặc MISSING_ITEM (đơn đã giao, cần mô tả, sản phẩm thiếu và ảnh).")
    @PostMapping("/orders/{orderId}/complaints")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> complain(
            @PathVariable UUID orderId, @Valid @RequestBody ComplaintRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.createComplaint(userId, orderId, request)));
    }

    @Operation(summary = "Phản hồi khiếu nại giao trễ",
            description = "MANAGER đã nhận yêu cầu. Chỉ cho LATE_DELIVERY, hoàn tất yêu cầu.")
    @PatchMapping("/support-requests/{id}/reply")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> reply(
            @PathVariable UUID id, @Valid @RequestBody ReplyComplaintRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                service.reply(SecurityUtils.getCurrentUserId(), id, request)));
    }

    @Operation(summary = "Lấy bảng giá ship cho đơn giao bù",
            description = "MANAGER. Chỉ cho MISSING_ITEM, COD = 0. Lấy rateId để tạo đơn bù.")
    @GetMapping("/support-requests/{id}/shipping-rates")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<List<ShippingRateResponse>>> rates(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.getReplacementRates(id)));
    }

    @Operation(summary = "Tạo đơn giao bù",
            description = "MANAGER đã nhận yêu cầu. cause = PACKING_MISSING (không trừ kho), LOST hoặc DAMAGED (trừ kho). Khách không trả tiền.")
    @PostMapping("/support-requests/{id}/replacement")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> replacement(
            @PathVariable UUID id, @Valid @RequestBody CreateReplacementRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                service.createReplacement(SecurityUtils.getCurrentUserId(), id, request)));
    }
}
