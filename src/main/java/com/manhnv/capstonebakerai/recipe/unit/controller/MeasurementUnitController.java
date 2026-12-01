package com.manhnv.capstonebakerai.recipe.unit.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.recipe.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.unit.dto.MeasurementUnitRequest;
import com.manhnv.capstonebakerai.recipe.unit.dto.MeasurementUnitResponse;
import com.manhnv.capstonebakerai.recipe.unit.service.MeasurementUnitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/units")
@RequiredArgsConstructor
@Tag(name = "MeasurementUnitController", description = "Đơn vị đo dùng trong nguyên liệu của công thức")
public class MeasurementUnitController {

    private final MeasurementUnitService unitService;

    @Operation(summary = "Lấy danh sách đơn vị", description = """
            status mặc định PUBLISHED. status=AI_GENERATED là danh sách chờ duyệt, chỉ ADMIN/MANAGER/BAKER_STAFF xem được.
            usageCount là số dòng nguyên liệu công thức đang dùng đơn vị.
            """)
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<MeasurementUnitResponse>>> getAll(
            @RequestParam(value = "status", required = false) CatalogStatus status,
            @RequestParam(value = "search", required = false) String search,
            @ParameterObject
            @PageableDefault(page = 0, size = 10)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = "name", direction = Sort.Direction.ASC)
            }) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(unitService.getAll(status, search, pageable)));
    }

    @Operation(summary = "Lấy đơn vị theo id")
    @GetMapping("/{unitId}")
    public ResponseEntity<ApiResponse<MeasurementUnitResponse>> getById(@PathVariable UUID unitId) {
        return ResponseEntity.ok(ApiResponse.success(unitService.getById(unitId)));
    }

    @Operation(summary = "Tạo đơn vị", description = "Trùng tên với đơn vị AI_GENERATED thì đơn vị đó được chuyển sang PUBLISHED.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping
    public ResponseEntity<ApiResponse<MeasurementUnitResponse>> create(@Valid @RequestBody MeasurementUnitRequest request) {
        return ResponseEntity.ok(ApiResponse.success(unitService.create(request)));
    }

    @Operation(summary = "Cập nhật tên đơn vị")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PutMapping("/{unitId}")
    public ResponseEntity<ApiResponse<MeasurementUnitResponse>> update(@PathVariable UUID unitId,
                                                                       @Valid @RequestBody MeasurementUnitRequest request) {
        return ResponseEntity.ok(ApiResponse.success(unitService.update(unitId, request)));
    }

    @Operation(summary = "Duyệt đơn vị AI_GENERATED", description = "Chuyển sang PUBLISHED; name tuỳ chọn để đổi tên khi duyệt.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PatchMapping("/{unitId}/approve")
    public ResponseEntity<ApiResponse<MeasurementUnitResponse>> approve(@PathVariable UUID unitId,
                                                                        @Valid @RequestBody(required = false) ApproveCatalogItemRequest request) {
        return ResponseEntity.ok(ApiResponse.success(unitService.approve(unitId, request)));
    }

    @Operation(summary = "Xoá đơn vị", description = "Đơn vị đang được công thức dùng trả 409 UNIT_IN_USE.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{unitId}")
    public ResponseEntity<ApiResponse<String>> delete(@PathVariable UUID unitId) {
        unitService.delete(unitId);
        return ResponseEntity.ok(ApiResponse.success("Deleted"));
    }
}
