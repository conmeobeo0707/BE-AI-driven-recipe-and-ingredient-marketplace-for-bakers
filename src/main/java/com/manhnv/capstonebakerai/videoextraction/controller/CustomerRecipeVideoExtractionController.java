package com.manhnv.capstonebakerai.videoextraction.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeExtractionDiscrepancyResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionRequest;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeVideoExtractionJobResponse;
import com.manhnv.capstonebakerai.videoextraction.service.RecipeVideoExtractionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recipes/video-extractions")
@RequiredArgsConstructor
@Tag(name = "CustomerRecipeVideoExtractionController", description = "Customer dùng AI (Gemini) đọc video và lưu thành recipe.")
public class CustomerRecipeVideoExtractionController {

    private final RecipeVideoExtractionService extractionService;

    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(
            summary = "Tạo job tóm tắt video thành recipe (xử lý nền)",
            description = """
                    Role CUSTOMER. mediaId là media VIDEO đã upload qua POST /api/v1/media/videos (mp4, mov, webm).
                    Trả 202 ngay với job (status PENDING); AI chạy nền. Client polling
                    GET /api/v1/recipes/video-extractions/jobs/{jobId} (khoảng 3-5 giây một lần) tới khi status là SUCCEEDED hoặc FAILED.
                    Response của POST là job, không chứa recipe. Khi job SUCCEEDED, GET job trả result gồm
                    recipe (giống GET /api/v1/recipes/{id}) và discrepancies.
                    FAILED: errorCode/errorMessage là các mã lỗi AI (AI_TIMEOUT, AI_UNAVAILABLE, AI_QUOTA_EXCEEDED,
                    AI_INVALID_RESPONSE, AI_REFUSED, NOT_A_RECIPE, VIDEO_NOT_READABLE, EXTRACTION_FAILED).
                    Các lỗi này chỉ xuất hiện trong job, POST vẫn trả 202.
                    Idempotent theo mediaId: gửi lại cùng mediaId khi job đang chạy hoặc đã SUCCEEDED (recipe còn tồn tại)
                    trả lại đúng job đó với reused = true, vẫn HTTP 202, không trừ điểm lần hai.
                    Job FAILED, hoặc recipe của job SUCCEEDED đã bị xoá, thì gửi lại sẽ tạo job mới (reused = false, trừ điểm lại).
                    Lỗi trả ngay trong request này, trước khi tạo job và trước khi trừ điểm:
                    EXTRACTION_NOT_CONFIGURED (503), CUSTOMER_PROFILE_NOT_FOUND (404), MEDIA_NOT_FOUND (404),
                    MEDIA_ACCESS_DENIED (403), MEDIA_NOT_VIDEO (400), UNSUPPORTED_VIDEO_TYPE (415),
                    VIDEO_TOO_LARGE (413, quá app.recipe-video-extraction.max-video-bytes, mặc định 100MB), VIDEO_NOT_READABLE (422).
                    Không đủ điểm: INSUFFICIENT_POINTS (402), không tạo job.
                    Hàng đợi đầy: EXTRACTION_BUSY (503) kèm header Retry-After (giây, mặc định 120); điểm đã được hoàn.
                    Job quá app.recipe-video-extraction.job-timeout (mặc định 30 phút) bị đánh FAILED với AI_TIMEOUT và hoàn điểm.
                    Lưu recipe (status PERSONAL), recipe_steps, recipe_ingredients, recipe_tools, recipe_extraction_discrepancy.
                    Recipe xuất hiện trong GET /api/v1/recipes/search?recipeStatus=PERSONAL của chính customer đó.
                    Video không phải hướng dẫn làm bánh: job FAILED với NOT_A_RECIPE và không lưu recipe.
                    Category: tên trùng (không phân biệt hoa thường, dấu) với category có sẵn thì gắn category đó,
                    không thì gắn category "Khác".
                    Ingredient: so tên với ingredients và ingredient_aliases; Tool: so tên với tools; Unit: so tên với units và unit aliases.
                    So khớp cả bản PUBLISHED lẫn AI_GENERATED. Không khớp thì tạo ingredient/tool/unit mới với status AI_GENERATED
                    để staff duyệt; cùng một tên trong một video chỉ tạo một lần.
                    Một nguyên liệu/dụng cụ có thể xuất hiện ở nhiều dòng của công thức.
                    Sai lệch: tổng nguyên liệu, thời gian chuẩn bị/nấu/tổng video đưa ra không khớp chính xác với các bước
                    thì vẫn lưu recipe và trả về discrepancies (không có ngưỡng dung sai).
                    prepTimeMinutes/cookTimeMinutes luôn bằng tổng thời gian các bước PREPARATION/COOKING.
                    Tổng nguyên liệu nhỏ hơn lượng các bước cộng lại thì lưu theo các bước; lớn hơn thì giữ tổng của video.
                    Video không đưa tổng thì lấy các bước cộng lại và không báo sai lệch.
                    cause=VIDEO_INCONSISTENT khi mọi số liên quan đều do video nói/hiện ra,
                    AI_ESTIMATE khi có số AI ước lượng hoặc quy đổi. MISSING_DATA khi bước thiếu thời gian/lượng nên không đối chiếu được.
                    Trừ điểm loyalty theo app.loyalty.recipe-video-price (mặc định 5) khi tạo job mới.
                    Job FAILED vì AI lỗi (quá tải, timeout, kết quả không đọc được) hoặc lưu thất bại thì hoàn điểm.
                    Job FAILED với AI_REFUSED hoặc NOT_A_RECIPE thì không hoàn điểm.
                    Khi SUCCEEDED, result.sourceStats cho biết tỉ lệ thông tin do video nói, hiện chữ hoặc cho thấy (stated), AI ước lượng
                    (estimated), hệ thống tự tính (derived) hoặc thiếu (missing), dạng cây recipe → recipeInfo/ingredients/tools/steps;
                    được tính và lưu cùng lúc job SUCCEEDED, job cũ trả null.
                    Job thường mất 30 giây đến vài phút tuỳ độ dài video.
                    """
    )
    public ApiResponse<RecipeVideoExtractionJobResponse> submit(@Valid @RequestBody RecipeVideoExtractionRequest request) {
        return ApiResponse.success(extractionService.submit(request.mediaId()));
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/jobs/{jobId}")
    @Operation(
            summary = "Xem trạng thái job tóm tắt video",
            description = """
                    Role CUSTOMER, chỉ người tạo job (job của người khác trả 404 JOB_NOT_FOUND).
                    Job không tồn tại cũng trả 404 JOB_NOT_FOUND. Field reused luôn là false ở API này.
                    PENDING/PROCESSING: tiếp tục polling. SUCCEEDED: result có recipe + discrepancies + sourceStats
                    (sourceStats null với job tạo trước khi có tính năng này)
                    (result null nếu recipe đã bị xoá). Dừng polling khi SUCCEEDED hoặc FAILED.
                    FAILED: errorCode/errorMessage; điểm đã được hoàn trừ khi lỗi là AI_REFUSED hoặc NOT_A_RECIPE.
                    """
    )
    public ApiResponse<RecipeVideoExtractionJobResponse> getJob(@PathVariable UUID jobId) {
        return ApiResponse.success(extractionService.getJob(jobId));
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/recipes/{recipeId}/discrepancies")
    @Operation(
            summary = "Xem sai lệch AI ghi nhận khi tạo recipe từ video",
            description = """
                    Role CUSTOMER, chỉ chủ recipe. Trả danh sách rỗng nếu recipe không tạo từ video hoặc không có sai lệch.
                    Sai lệch là bản ghi lúc tạo recipe, không cập nhật khi recipe được sửa sau đó;
                    recipeIngredientId thành null khi nguyên liệu đó bị xoá hoặc recipe được cập nhật lại danh sách nguyên liệu.
                    """
    )
    public ApiResponse<List<RecipeExtractionDiscrepancyResponse>> discrepancies(@PathVariable UUID recipeId) {
        return ApiResponse.success(extractionService.discrepancies(recipeId));
    }
}
