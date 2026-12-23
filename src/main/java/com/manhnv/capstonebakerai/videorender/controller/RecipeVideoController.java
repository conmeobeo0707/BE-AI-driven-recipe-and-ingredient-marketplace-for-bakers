package com.manhnv.capstonebakerai.videorender.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.videorender.dto.request.CreateRecipeVideoRequest;
import com.manhnv.capstonebakerai.videorender.dto.request.RegenerateVideoClipRequest;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;
import com.manhnv.capstonebakerai.videorender.dto.response.VideoActionClipResponse;
import com.manhnv.capstonebakerai.videorender.mapper.VideoActionClipMapper;
import com.manhnv.capstonebakerai.videorender.service.RecipeVideoService;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipes")
@RequiredArgsConstructor
public class RecipeVideoController {

    private final RecipeVideoService recipeVideoService;
    private final VideoClipLibrary clipLibrary;

    @Operation(summary = "Tạo video cho recipe bằng Shotstack", description = "Nhận recipeId, lấy thông tin recipe, category, ảnh, tools, ingredients và các bước từ DB để Shotstack dựng video có giọng đọc tiếng Việt. Trả về ngay với trạng thái PLANNING (renderId null); việc lên kịch bản, tạo clip và render chạy nền, kết quả báo qua thông báo.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping(value = "/videos/render", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<RecipeVideoRenderResponse>> createRecipeVideo(
            @Valid @RequestBody CreateRecipeVideoRequest request) {
        return ResponseEntity.accepted().body(ApiResponse.success(recipeVideoService.createVideo(request)));
    }

    @Operation(summary = "Tạo sẵn thư viện clip AI thao tác làm bánh", description = "Gửi yêu cầu tạo clip AI (mỗi thao tác có sẵn × số góc quay `variants`, tối đa 3) cho những clip thư viện chưa có. Clip đã có không bị tạo lại. Tốn credit Shotstack. Trả về số clip vừa bắt đầu tạo.")
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/videos/clips/warmup")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> warmUpClips(
            @RequestParam(defaultValue = "3") int variants) {
        return ResponseEntity.accepted().body(ApiResponse.success(Map.of("started", clipLibrary.warmUp(variants))));
    }

    @Operation(summary = "Danh sách clip AI trong thư viện", description = "Xem các clip thao tác dùng chung cho mọi video, có thể lọc theo `status` (PENDING, DONE, FAILED).")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @GetMapping("/videos/clips")
    public ResponseEntity<ApiResponse<List<VideoActionClipResponse>>> listClips(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(
                clipLibrary.clips(status).stream().map(VideoActionClipMapper::toDTO).toList()));
    }

    @Operation(summary = "Tạo lại một clip AI bị lỗi", description = "Tạo lại clip cho các video sau này, có thể gửi `prompt` mới (tiếng Anh, không gồm góc quay, ít nhất 8 ký tự và 2 từ). Video đã render không bị ảnh hưởng. Nếu tạo lại lỗi, clip cũ được giữ: `status` DONE kèm `errorMessage`. Mỗi lần gọi tốn credit; 409 nếu clip đang được tạo.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @PostMapping("/videos/clips/{clipId}/regenerate")
    public ResponseEntity<ApiResponse<VideoActionClipResponse>> regenerateClip(
            @PathVariable UUID clipId, @Valid @RequestBody(required = false) RegenerateVideoClipRequest request) {
        return ResponseEntity.accepted().body(ApiResponse.success(VideoActionClipMapper.toDTO(
                clipLibrary.regenerate(clipId, request == null ? null : request.getPrompt()))));
    }

    @Operation(summary = "Xóa một clip AI trong thư viện", description = "Xóa hẳn clip và file của nó, không khôi phục được. Video đã render không bị ảnh hưởng; video sau này cần thao tác đó sẽ tạo lại clip (có thể tốn credit). 404 nếu không có clip; 409 nếu clip đang được tạo hoặc có video bất kỳ đang được tạo.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/videos/clips/{clipId}")
    public ResponseEntity<ApiResponse<VideoActionClipResponse>> deleteClip(@PathVariable UUID clipId) {
        return ResponseEntity.ok(ApiResponse.success(VideoActionClipMapper.toDTO(clipLibrary.delete(clipId))));
    }

    @Operation(summary = "Xem trạng thái tạo video của recipe", description = "Lần tạo video gần nhất của recipe. `status`: PLANNING (viết kịch bản, tạo giọng đọc), GENERATING_CLIPS (tạo clip AI), PROCESSING (Shotstack đang render), DONE (có `videoUrl`), FAILED (lỗi hoặc đã huỷ, xem `errorMessage`). Nên gọi lại khoảng 10 giây một lần và dừng khi DONE hoặc FAILED. 404 nếu recipe chưa từng tạo video.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @GetMapping("/{recipeId}/videos/render")
    public ResponseEntity<ApiResponse<RecipeVideoRenderResponse>> getRecipeVideoStatus(@PathVariable UUID recipeId) {
        return ResponseEntity.ok(ApiResponse.success(recipeVideoService.getLatestRender(recipeId)));
    }

    @Operation(summary = "Huỷ render video đang xử lý cho recipe", description = "Đánh dấu render đang PLANNING, GENERATING_CLIPS hoặc PROCESSING của recipe là FAILED để có thể tạo lại; 404 nếu không có render nào đang xử lý.")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
    @DeleteMapping("/{recipeId}/videos/render")
    public ResponseEntity<ApiResponse<RecipeVideoRenderResponse>> cancelRecipeVideo(@PathVariable UUID recipeId) {
        return ResponseEntity.ok(ApiResponse.success(recipeVideoService.cancelProcessingRender(recipeId)));
    }
}
