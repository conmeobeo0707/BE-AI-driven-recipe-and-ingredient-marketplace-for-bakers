package com.manhnv.capstonebakerai.catalog.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitAliasResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.SaveMeasurementUnitAliasRequest;
import com.manhnv.capstonebakerai.catalog.service.MeasurementUnitAliasService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/units/{unitId}/aliases")
@RequiredArgsConstructor
@Tag(name = "MeasurementUnitAliasController", description = "STAFF quản lý tên gọi khác của đơn vị, ví dụ gram, gr cho g")
public class MeasurementUnitAliasController {

    private final MeasurementUnitAliasService aliasService;

    @PreAuthorize("isAuthenticated()")
    @GetMapping
    @Operation(summary = "Xem alias của đơn vị")
    public ApiResponse<List<MeasurementUnitAliasResponse>> getAll(@PathVariable UUID unitId) {
        return ApiResponse.success(aliasService.getAliases(unitId));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Thêm alias", description = """
            alias bắt buộc, tối đa 50 ký tự. Đã là alias của đơn vị này trả 409 ALIAS_ALREADY_EXISTS;
            đã là tên hoặc alias của đơn vị khác trả 409 NAME_ALREADY_IN_USE.
            """)
    public ApiResponse<MeasurementUnitAliasResponse> add(@PathVariable UUID unitId,
                                                         @Valid @RequestBody SaveMeasurementUnitAliasRequest request) {
        return ApiResponse.success(aliasService.add(unitId, request));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PutMapping("/{aliasId}")
    @Operation(summary = "Sửa alias")
    public ApiResponse<MeasurementUnitAliasResponse> update(@PathVariable UUID unitId, @PathVariable UUID aliasId,
                                                            @Valid @RequestBody SaveMeasurementUnitAliasRequest request) {
        return ApiResponse.success(aliasService.update(unitId, aliasId, request));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{aliasId}")
    @Operation(summary = "Xoá alias")
    public ApiResponse<Void> delete(@PathVariable UUID unitId, @PathVariable UUID aliasId) {
        aliasService.delete(unitId, aliasId);
        return ApiResponse.success(null);
    }
}
