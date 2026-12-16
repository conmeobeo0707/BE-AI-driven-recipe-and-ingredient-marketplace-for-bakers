package com.manhnv.capstonebakerai.catalog.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.service.IngredientService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import org.springframework.data.domain.Pageable;

import com.manhnv.capstonebakerai.catalog.service.excel.CatalogExcelSupport;
import com.manhnv.capstonebakerai.catalog.service.excel.IngredientExcelService;
import com.manhnv.capstonebakerai.catalog.service.excel.dto.CatalogImportResultResponse;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ingredients")
@RequiredArgsConstructor
public class IngredientController {

    private final IngredientService ingredientService;
    private final IngredientExcelService ingredientExcelService;

    @Operation(summary = "Lấy tất cả ingredients", description = """
            status mặc định PUBLISHED. status=AI_GENERATED là danh sách chờ duyệt, chỉ ADMIN/MANAGER/BAKER_STAFF xem được.
            usageCount là số dòng nguyên liệu công thức đang dùng ingredient; allergens là các chất gây dị ứng đã gắn.
            allergenId: chỉ lấy nguyên liệu có chứa chất đó. missingAllergenInfo=true: chỉ lấy nguyên liệu chưa gắn
            chất nào (để Baker Staff bổ sung); khi bật thì allergenId bị bỏ qua.
            vegetarianStatus: lọc theo trạng thái ăn chay (UNKNOWN = chưa gắn, để Baker Staff bổ sung); chỉ áp dụng
            khi không dùng missingAllergenInfo hay allergenId. Mỗi nguyên liệu trả về kèm vegetarianStatus.
            """)
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<IngredientResponse>>> getAll(
            @RequestParam(value = "status", required = false) CatalogStatus status,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "allergenId", required = false) UUID allergenId,
            @RequestParam(value = "missingAllergenInfo", defaultValue = "false") boolean missingAllergenInfo,
            @RequestParam(value = "vegetarianStatus", required = false) VegetarianStatus vegetarianStatus,
            @ParameterObject
            @PageableDefault(page = 0, size = 10)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = "name", direction = Sort.Direction.ASC)
            }) Pageable pageable) {

        PageResponse<IngredientResponse> resp = ingredientService.getAll(status, search, allergenId, missingAllergenInfo,
                vegetarianStatus, pageable);
        return ResponseEntity.ok(ApiResponse.success(resp));
    }

    @Operation(summary = "Lấy ingredient theo id")
    @GetMapping("/{ingredientId}")
    public ResponseEntity<ApiResponse<IngredientResponse>> getById(@PathVariable UUID ingredientId) {
        return ResponseEntity.ok(ApiResponse.success(ingredientService.getById(ingredientId)));
    }

    @Operation(summary = "Tạo ingredient mới", description = "Request body: name bắt buộc; unit nằm ở recipe ingredient. allergenIds tùy chọn: các chất gây dị ứng đang active mà nguyên liệu chứa. vegetarianStatus tùy chọn (mặc định UNKNOWN).")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping
    public ResponseEntity<ApiResponse<IngredientResponse>> create(@Valid @RequestBody IngredientRequest request) {
        return ResponseEntity.ok(ApiResponse.success(ingredientService.create(request)));
    }

    @Operation(summary = "Tải file Excel mẫu để import nguyên liệu",
            description = "Sheet NhapLieu có cột Tên và Alias (cách nhau bằng ;). Sheet DuLieuHienCo liệt kê nguyên liệu đang có để tham khảo.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> downloadImportTemplate() {
        return CatalogExcelSupport.download(IngredientExcelService.SPEC.fileName(), ingredientExcelService.buildTemplate());
    }

    @Operation(summary = "Import nguyên liệu từ file Excel", description = """
            Chỉ thêm mới, không sửa hay xoá dữ liệu cũ. Tên đã có thì bỏ qua (SKIPPED) nhưng vẫn thêm alias mới;
            nguyên liệu AI_GENERATED trùng tên thì được duyệt (PUBLISHED). dryRun=true chỉ kiểm tra, không lưu.
            Có lỗi thì trả 400 kèm danh sách lỗi theo dòng và không lưu gì.
            """)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<CatalogImportResultResponse>> importExcel(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun) {
        return ResponseEntity.ok(ApiResponse.success(ingredientExcelService.importFile(file, dryRun)));
    }

    @Operation(summary = "Cập nhật ingredient", description = "Request body: name bắt buộc; unit nằm ở recipe ingredient. allergenIds: null giữ nguyên, [] xóa hết, danh sách thì thay toàn bộ; chất mới gắn phải đang active, chất đã gắn từ trước được giữ dù Admin đã tắt (INVALID_ALLERGEN_SELECTION nếu sai). vegetarianStatus: null giữ nguyên. Dùng được cho cả nguyên liệu AI_GENERATED trước hoặc sau khi duyệt.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PutMapping("/{ingredientId}")
    public ResponseEntity<ApiResponse<IngredientResponse>> update(@PathVariable UUID ingredientId,
                                                                  @Valid @RequestBody IngredientRequest request) {
        return ResponseEntity.ok(ApiResponse.success(ingredientService.update(ingredientId, request)));
    }

    @Operation(summary = "Duyệt ingredient AI_GENERATED", description = "Chuyển sang PUBLISHED; name tuỳ chọn để đổi tên khi duyệt. vegetarianStatus giữ nguyên (AI tạo thì là UNKNOWN): gắn bằng PUT /api/v1/ingredients/{id}.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PatchMapping("/{ingredientId}/approve")
    public ResponseEntity<ApiResponse<IngredientResponse>> approve(@PathVariable UUID ingredientId,
                                                                   @Valid @RequestBody(required = false) ApproveCatalogItemRequest request) {
        return ResponseEntity.ok(ApiResponse.success(ingredientService.approve(ingredientId, request)));
    }

    @Operation(summary = "Xóa ingredient", description = "Nguyên liệu đang được công thức dùng trả 409 INGREDIENT_IN_USE.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{ingredientId}")
    public ResponseEntity<ApiResponse<String>> delete(@PathVariable UUID ingredientId) {
        ingredientService.delete(ingredientId);
        return ResponseEntity.ok(ApiResponse.success("Deleted"));
    }
}
