package com.manhnv.capstonebakerai.videorender.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.videorender.dto.request.CreateRecipeVideoRequest;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;
import com.manhnv.capstonebakerai.videorender.service.RecipeVideoService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipes")
@RequiredArgsConstructor
public class RecipeVideoController {

    private final RecipeVideoService recipeVideoService;

    @Operation(summary = "Tạo video cho recipe bằng Shotstack", description = "Nhận recipeId, lấy thông tin recipe, category, ảnh, tools, ingredients và các bước từ DB để Shotstack dựng video có giọng đọc tiếng Việt. Trả về renderId cùng trạng thái PROCESSING.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping(value = "/videos/render", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<RecipeVideoRenderResponse>> createRecipeVideo(
            @Valid @RequestBody CreateRecipeVideoRequest request) {
        return ResponseEntity.accepted().body(ApiResponse.success(recipeVideoService.createVideo(request)));
    }

    @Operation(summary = "Huỷ render video đang xử lý cho recipe", description = "Đánh dấu render đang PROCESSING của recipe là FAILED để có thể tạo lại; 404 nếu không có render nào đang xử lý.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{recipeId}/videos/render")
    public ResponseEntity<ApiResponse<RecipeVideoRenderResponse>> cancelRecipeVideo(@PathVariable UUID recipeId) {
        return ResponseEntity.ok(ApiResponse.success(recipeVideoService.cancelProcessingRender(recipeId)));
    }
}
