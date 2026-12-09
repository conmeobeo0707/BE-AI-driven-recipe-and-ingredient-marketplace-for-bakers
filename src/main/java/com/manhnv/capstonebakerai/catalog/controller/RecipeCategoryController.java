package com.manhnv.capstonebakerai.catalog.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.RecipeCategoryRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.RecipeCategoryResponse;
import com.manhnv.capstonebakerai.catalog.service.RecipeCategoryService;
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
import com.manhnv.capstonebakerai.catalog.service.excel.RecipeCategoryExcelService;
import com.manhnv.capstonebakerai.catalog.service.excel.dto.CatalogImportResultResponse;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipe-categories")
@RequiredArgsConstructor
public class RecipeCategoryController {

    private final RecipeCategoryService recipeCategoryService;
    private final RecipeCategoryExcelService recipeCategoryExcelService;

    @Operation(summary = "Lấy danh sách categories (search + pagination + sorting)")
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<RecipeCategoryResponse>>> getAll(
            @RequestParam(value = "search", required = false) String search,
            @ParameterObject
            @PageableDefault(page = 0, size = 10)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = "name", direction = Sort.Direction.ASC)
            }) Pageable pageable) {

        PageResponse<RecipeCategoryResponse> resp = recipeCategoryService.getAll(search, pageable);
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @Operation(summary = "Lấy recipe category theo id")
    @GetMapping("/{categoryId}")
    public ResponseEntity<ApiResponse<RecipeCategoryResponse>> getById(@PathVariable UUID categoryId) {
        RecipeCategoryResponse resp = recipeCategoryService.getById(categoryId);
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @Operation(summary = "Tạo recipe category mới", description = "Request body: name bắt buộc, không được null.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping
    public ResponseEntity<ApiResponse<RecipeCategoryResponse>> create(@Valid @RequestBody RecipeCategoryRequest request) {
        RecipeCategoryResponse resp = recipeCategoryService.create(request);
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @Operation(summary = "Tải file Excel mẫu để import danh mục công thức",
            description = "Sheet NhapLieu có cột Tên. Sheet DuLieuHienCo liệt kê danh mục đang có để tham khảo.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> downloadImportTemplate() {
        return CatalogExcelSupport.download(RecipeCategoryExcelService.SPEC.fileName(),
                recipeCategoryExcelService.buildTemplate());
    }

    @Operation(summary = "Import danh mục công thức từ file Excel", description = """
            Chỉ thêm mới, không sửa hay xoá dữ liệu cũ. Tên đã có thì bỏ qua (SKIPPED). dryRun=true chỉ kiểm tra, không lưu.
            Có lỗi thì trả 400 kèm danh sách lỗi theo dòng và không lưu gì.
            """)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<CatalogImportResultResponse>> importExcel(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun) {
        return ResponseEntity.ok(ApiResponse.success(recipeCategoryExcelService.importFile(file, dryRun)));
    }

    @Operation(summary = "Cập nhật recipe category", description = "Request body: name bắt buộc, không được null. Đây là cập nhật tên, không phải partial update.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PutMapping("/{categoryId}")
    public ResponseEntity<ApiResponse<RecipeCategoryResponse>> update(@PathVariable UUID categoryId,
                                                                      @Valid @RequestBody RecipeCategoryRequest request) {
        RecipeCategoryResponse resp = recipeCategoryService.update(categoryId, request);
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @Operation(summary = "Xóa recipe category")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{categoryId}")
    public ResponseEntity<ApiResponse<String>> delete(@PathVariable UUID categoryId) {
        recipeCategoryService.delete(categoryId);
        return ResponseEntity.ok(ApiResponse.success("Deleted"));
    }
}
