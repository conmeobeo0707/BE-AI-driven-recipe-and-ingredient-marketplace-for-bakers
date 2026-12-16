package com.manhnv.capstonebakerai.support.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.support.dto.request.*;
import com.manhnv.capstonebakerai.support.dto.response.SupportRequestResponse;
import com.manhnv.capstonebakerai.support.service.SupportFileService;
import com.manhnv.capstonebakerai.support.service.SupportRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CUSTOMER')")
@Tag(name = "Hoàn tiền/khiếu nại - Customer", description = "Các API dành cho CUSTOMER")
public class CustomerSupportRequestController {

    private final SupportRequestService service;
    private final SupportFileService fileService;

    @Operation(summary = "Kiểm tra đơn có được yêu cầu hoàn tiền",
            description = "true khi đơn của mình đã hủy hoặc hoàn trả, đã thanh toán và chưa có yêu cầu hoàn tiền (trừ yêu cầu bị từ chối). Dùng để ẩn/hiện nút.")
    @GetMapping("/orders/{orderId}/refund-eligibility")
    public ResponseEntity<ApiResponse<Boolean>> eligibility(@PathVariable UUID orderId) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.canRequestRefund(userId, orderId)));
    }

    @Operation(summary = "Tạo yêu cầu hoàn tiền",
            description = "Gửi ngân hàng, số tài khoản, tên chủ tài khoản. Số tiền hoàn do hệ thống tính.")
    @PostMapping("/orders/{orderId}/refund-requests")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> createRefund(
            @PathVariable UUID orderId, @Valid @RequestBody RefundRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.createRefund(userId, orderId, request)));
    }

    @Operation(summary = "Upload ảnh bằng chứng khiếu nại",
            description = "JPG, PNG, WEBP, tối đa 5MB. Trả về URL.")
    @PostMapping(value = "/support-requests/evidences", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<String>> uploadEvidence(@RequestPart("file") MultipartFile file) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(fileService.upload(userId, "evidences", file)));
    }

    @Operation(summary = "Tạo khiếu nại",
            description = "reason = LATE_DELIVERY (cần mô tả) hoặc MISSING_ITEM (đơn đã giao, cần mô tả, sản phẩm thiếu và ảnh).")
    @PostMapping("/orders/{orderId}/complaints")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> complain(
            @PathVariable UUID orderId, @Valid @RequestBody ComplaintRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.createComplaint(userId, orderId, request)));
    }

    @Operation(summary = "Xem yêu cầu hoàn tiền/khiếu nại của đơn",
            description = "Chỉ đơn của mình. Gồm trạng thái, lý do từ chối, phản hồi, ảnh chuyển khoản, mã đơn bù.")
    @GetMapping("/orders/{orderId}/support-requests")
    public ResponseEntity<ApiResponse<List<SupportRequestResponse>>> getMine(@PathVariable UUID orderId) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.getMyRequests(userId, orderId)));
    }
}