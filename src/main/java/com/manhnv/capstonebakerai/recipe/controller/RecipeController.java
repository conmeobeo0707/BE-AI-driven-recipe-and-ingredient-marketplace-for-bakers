package com.manhnv.capstonebakerai.recipe.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.UpdateRecipeStatusRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeSummaryResponse;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.service.pdf.RecipePdfFile;
import com.manhnv.capstonebakerai.recipe.service.pdf.RecipePdfService;
import com.manhnv.capstonebakerai.recipe.service.RecipeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipes")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipeService;
    private final RecipePdfService recipePdfService;

    @Operation(summary = "Lấy recipe theo id")
    @GetMapping("/{recipeId}")
    public ResponseEntity<ApiResponse<RecipeResponse>> getById(@PathVariable UUID recipeId) {
        return ResponseEntity.ok(ApiResponse.success(recipeService.getById(recipeId)));
    }

    @Operation(summary = "Xuất recipe ra file PDF", description = """
            Trả về file PDF (A4) gồm thông tin chung, nguyên liệu, dụng cụ, các bước kèm ảnh từng bước.
            Mọi tài khoản đã đăng nhập xuất được recipe PUBLISHED; recipe PERSONAL chỉ chủ sở hữu;
            DRAFT/HIDDEN chỉ ADMIN, MANAGER, BAKER_STAFF. Không đủ quyền thì trả 404.
            """)
    @GetMapping(value = "/{recipeId}/export-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> exportPdf(@PathVariable UUID recipeId) {
        RecipePdfFile file = recipePdfService.export(recipeId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(file.content());
    }

    @Operation(summary = "Tạo recipe mới", description = "Request body: title, difficulty và recipeStatus bắt buộc; prepTimeMinutes, cookTimeMinutes, servings có thể bỏ trống. tools nhận danh sách toolId và quantity; ingredients nhận ingredientId, quantity và unit (tùy chọn, tối đa 50 ký tự); steps là các bước hướng dẫn; mỗi step nhận ingredients [{ingredientId, quantity}] và tools [{toolId, quantity}]. Người tạo lấy từ tài khoản đăng nhập.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping
    public ResponseEntity<ApiResponse<RecipeResponse>> create(@Valid @RequestBody RecipeRequest request) {
        return ResponseEntity.ok(ApiResponse.success(recipeService.create(request)));
    }

    @Operation(summary = "Cập nhật recipe", description = "Request body cập nhật toàn bộ recipe. tools nhận danh sách toolId và quantity; ingredients nhận ingredientId, quantity và unit (tùy chọn). Mỗi step nhận ingredients [{ingredientId, quantity}] và tools [{toolId, quantity}]. Cập nhật thay thế toàn bộ danh sách; null/không gửi hoặc [] sẽ xóa danh sách tương ứng.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PutMapping("/{recipeId}")
    public ResponseEntity<ApiResponse<RecipeResponse>> update(@PathVariable UUID recipeId,
                                                              @Valid @RequestBody RecipeRequest request) {
        return ResponseEntity.ok(ApiResponse.success(recipeService.update(recipeId, request)));
    }

    @Operation(summary = "Đổi trạng thái recipe", description = "Role ADMIN, MANAGER, BAKER_STAFF. Chỉ đổi recipeStatus sang PUBLISHED, HIDDEN hoặc DRAFT (PERSONAL trả 400). Không đổi được recipe PERSONAL (403). Chuyển sang PUBLISHED sẽ cập nhật publishedAt. Recipe HIDDEN chỉ ADMIN/MANAGER/BAKER_STAFF xem và tìm thấy. CUSTOMER không dùng được API này.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PatchMapping("/{recipeId}/status")
    public ResponseEntity<ApiResponse<RecipeResponse>> updateStatus(@PathVariable UUID recipeId,
                                                                    @Valid @RequestBody UpdateRecipeStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.success(recipeService.updateStatus(recipeId, request.status())));
    }

    @Operation(summary = "Xóa vĩnh viễn recipe", description = "Xóa hẳn recipe cùng steps, ingredients, tools, ảnh/video, comment, rating, bookmark, interaction, sai lệch video extraction. ADMIN/MANAGER/BAKER_STAFF xóa được mọi recipe (kể cả HIDDEN); CUSTOMER chỉ xóa được recipe PERSONAL do chính mình tạo (qua video extraction).")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF', 'CUSTOMER')")
    @DeleteMapping("/{recipeId}/permanent")
    public ResponseEntity<ApiResponse<String>> hardDelete(@PathVariable UUID recipeId) {
        recipeService.hardDelete(recipeId);
        return ResponseEntity.ok(ApiResponse.success("Deleted"));
    }

    @Operation(summary = "Tìm kiếm recipe", description = "Trả về danh sách recipe rút gọn (không có tools, ingredients, steps), kèm stepCount.")
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PageResponse<RecipeSummaryResponse>>> search(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) DifficultyEnum difficulty,
            @RequestParam(required = false) RecipeStatus recipeStatus,
            @Parameter(description = "true: bỏ các món có nguyên liệu chứa chất gây dị ứng Customer đang đăng nhập đã khai báo. "
                    + "Không có tác dụng với khách hoặc vai trò khác. Mỗi món trong kết quả có containsMyAllergens.")
            @RequestParam(defaultValue = "false") boolean excludeMyAllergens,
            @Parameter(description = "true: chỉ món chay (có trứng sữa), tức là mọi nguyên liệu đều đã được gắn VEGETARIAN. "
                    + "Mỗi món trong kết quả có vegetarianStatus: VEGETARIAN, NON_VEGETARIAN hoặc UNKNOWN (còn nguyên liệu chưa gắn).")
            @RequestParam(defaultValue = "false") boolean vegetarianOnly,
            @ParameterObject
            @PageableDefault(page = 0, size = 10)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = "createdAt", direction = Sort.Direction.DESC)
            }) Pageable pageable) {

        PageResponse<RecipeSummaryResponse> result = recipeService.search(
                userId,
                categoryId,
                search,
                difficulty,
                recipeStatus,
                excludeMyAllergens,
                vegetarianOnly,
                pageable
        );

        return ResponseEntity.ok(ApiResponse.success(result));
    }
}
