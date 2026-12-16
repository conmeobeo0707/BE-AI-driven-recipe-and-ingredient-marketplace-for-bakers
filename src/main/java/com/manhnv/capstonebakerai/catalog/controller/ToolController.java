package com.manhnv.capstonebakerai.catalog.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.ToolResponse;
import com.manhnv.capstonebakerai.catalog.service.ToolService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.manhnv.capstonebakerai.catalog.service.excel.CatalogExcelSupport;
import com.manhnv.capstonebakerai.catalog.service.excel.ToolExcelService;
import com.manhnv.capstonebakerai.catalog.service.excel.dto.CatalogImportResultResponse;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tools")
@RequiredArgsConstructor
public class ToolController {

    private final ToolService toolService;
    private final ToolExcelService toolExcelService;

    @Operation(summary = "Lấy danh sách tools (search + pagination + sorting)", description = """
            status mặc định PUBLISHED. status=AI_GENERATED là danh sách chờ duyệt, chỉ ADMIN/MANAGER/BAKER_STAFF xem được.
            usageCount là số dòng dụng cụ công thức đang dùng tool.
            """)
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ToolResponse>>> getAll(
            @RequestParam(value = "status", required = false) CatalogStatus status,
            @RequestParam(value = "search", required = false) String search,
            @ParameterObject
            @PageableDefault(page = 0, size = 10)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = "name", direction = Sort.Direction.ASC)
            }) Pageable pageable) {

        PageResponse<ToolResponse> resp = toolService.getAll(status, search, pageable);
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @Operation(summary = "Lấy tool theo id")
    @GetMapping("/{toolId}")
    public ResponseEntity<ApiResponse<ToolResponse>> getById(@PathVariable UUID toolId) {
        return ResponseEntity.ok(ApiResponse.success(toolService.getById(toolId)));
    }

    @Operation(summary = "Tạo tool mới", description = "Request body: name bắt buộc.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping
    public ResponseEntity<ApiResponse<ToolResponse>> create(@Valid @RequestBody ToolRequest request) {
        return ResponseEntity.ok(ApiResponse.success(toolService.create(request)));
    }

    @Operation(summary = "Tải file Excel mẫu để import dụng cụ",
            description = "Sheet NhapLieu có cột Tên. Sheet DuLieuHienCo liệt kê dụng cụ đang có để tham khảo.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> downloadImportTemplate() {
        return CatalogExcelSupport.download(ToolExcelService.SPEC.fileName(), toolExcelService.buildTemplate());
    }

    @Operation(summary = "Import dụng cụ từ file Excel", description = """
            Chỉ thêm mới, không sửa hay xoá dữ liệu cũ. Tên đã có thì bỏ qua (SKIPPED);
            dụng cụ AI_GENERATED trùng tên thì được duyệt (PUBLISHED). dryRun=true chỉ kiểm tra, không lưu.
            Có lỗi thì trả 400 kèm danh sách lỗi theo dòng và không lưu gì.
            """)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<CatalogImportResultResponse>> importExcel(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun) {
        return ResponseEntity.ok(ApiResponse.success(toolExcelService.importFile(file, dryRun)));
    }

    @Operation(summary = "Cập nhật tool", description = "Request body: name bắt buộc. Đây là cập nhật toàn bộ, không phải partial update.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PutMapping("/{toolId}")
    public ResponseEntity<ApiResponse<ToolResponse>> update(@PathVariable UUID toolId,
                                                            @Valid @RequestBody ToolRequest request) {
        return ResponseEntity.ok(ApiResponse.success(toolService.update(toolId, request)));
    }

    @Operation(summary = "Duyệt tool AI_GENERATED", description = "Chuyển sang PUBLISHED; name tuỳ chọn để đổi tên khi duyệt.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PatchMapping("/{toolId}/approve")
    public ResponseEntity<ApiResponse<ToolResponse>> approve(@PathVariable UUID toolId,
                                                             @Valid @RequestBody(required = false) ApproveCatalogItemRequest request) {
        return ResponseEntity.ok(ApiResponse.success(toolService.approve(toolId, request)));
    }

    @Operation(summary = "Xóa tool", description = "Dụng cụ đang được công thức dùng trả 409 TOOL_IN_USE.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{toolId}")
    public ResponseEntity<ApiResponse<String>> delete(@PathVariable UUID toolId) {
        toolService.delete(toolId);
        return ResponseEntity.ok(ApiResponse.success("Deleted"));
    }
}
