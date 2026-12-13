package com.manhnv.capstonebakerai.support.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.shipment.dto.response.ShippingRateResponse;
import com.manhnv.capstonebakerai.support.dto.request.*;
import com.manhnv.capstonebakerai.support.dto.response.SupportRequestResponse;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.service.SupportFileService;
import com.manhnv.capstonebakerai.support.service.SupportRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/support-requests")
@RequiredArgsConstructor
@PreAuthorize("hasRole('MANAGER')")
@Tag(name = "Hoàn tiền/khiếu nại - Staff", description = "Các API xử lý yêu cầu, quyền MANAGER")
public class StaffSupportRequestController {

    private final SupportRequestService service;
    private final SupportFileService fileService;

    @Operation(summary = "Danh sách yêu cầu hoàn tiền/khiếu nại",
            description = "Có phân trang, lọc theo status (không bắt buộc).")
    @GetMapping
    public ResponseEntity<ApiResponse<Page<SupportRequestResponse>>> getAll(
            @RequestParam(required = false) RequestStatus status, Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(service.getAll(status, pageable)));
    }

    @Operation(summary = "Nhận xử lý yêu cầu",
            description = "PENDING sang IN_PROGRESS. Sau đó chỉ người nhận được xử lý.")
    @PatchMapping("/{id}/claim")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> claim(@PathVariable UUID id) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.claim(userId, id)));
    }

    @Operation(summary = "Upload ảnh chuyển khoản",
            description = "JPG, PNG, WEBP, tối đa 5MB. Trả về URL.")
    @PostMapping(value = "/proofs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<String>> uploadProof(@RequestPart("file") MultipartFile file) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(fileService.upload(userId, "proofs", file)));
    }

    @Operation(summary = "Xác nhận đã hoàn tiền",
            description = "Chỉ cho loại REFUND, bắt buộc ảnh giao dịch. Tạo phiếu chi REFUND.")
    @PatchMapping("/{id}/complete")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> complete(
            @PathVariable UUID id, @Valid @RequestBody CompleteRefundRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.complete(userId, id, request)));
    }

    @Operation(summary = "Từ chối yêu cầu",
            description = "Bắt buộc lý do. Áp dụng cho cả hoàn tiền và khiếu nại.")
    @PatchMapping("/{id}/reject")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> reject(
            @PathVariable UUID id, @Valid @RequestBody RejectSupportRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.reject(userId, id, request)));
    }

    @Operation(summary = "Phản hồi khiếu nại giao trễ",
            description = "Chỉ cho LATE_DELIVERY, hoàn tất yêu cầu.")
    @PatchMapping("/{id}/reply")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> reply(
            @PathVariable UUID id, @Valid @RequestBody ReplyComplaintRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.reply(userId, id, request)));
    }

    @Operation(summary = "Lấy bảng giá ship cho đơn giao bù",
            description = "Chỉ cho MISSING_ITEM, COD = 0. Lấy rateId để tạo đơn bù.")
    @GetMapping("/{id}/shipping-rates")
    public ResponseEntity<ApiResponse<List<ShippingRateResponse>>> rates(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.getReplacementRates(id)));
    }

    @Operation(summary = "Tạo đơn giao bù",
            description = "cause = PACKING_MISSING (không trừ kho), LOST hoặc DAMAGED (trừ kho). Khách không trả tiền.")
    @PostMapping("/{id}/replacement")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> replacement(
            @PathVariable UUID id, @Valid @RequestBody CreateReplacementRequest request) {
        UUID userId = SecurityUtils.getCurrentUserId();
        return ResponseEntity.ok(ApiResponse.success(service.createReplacement(userId, id, request)));
    }

    @Operation(summary = "Chi tiết yêu cầu")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SupportRequestResponse>> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.getById(id)));
    }
}