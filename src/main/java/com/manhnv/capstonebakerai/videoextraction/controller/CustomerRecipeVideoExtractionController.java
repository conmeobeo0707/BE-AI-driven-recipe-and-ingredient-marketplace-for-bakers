package com.manhnv.capstonebakerai.videoextraction.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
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
                    Role CUSTOMER. mediaId là media VIDEO đã upload qua POST /api/v1/media/videos/complete (mp4, mov, webm).
                    Trả 202 ngay với job (status PENDING); AI chạy nền. Client polling
                    GET /api/v1/recipes/video-extractions/jobs/{jobId} (khoảng 3-5 giây một lần) tới khi status là SUCCEEDED hoặc FAILED.
                    Response của POST là job, không chứa recipe. Khi job SUCCEEDED, GET job trả result gồm
                    recipe (giống GET /api/v1/recipes/{id}) và quality (summary, warnings).
                    FAILED: errorCode/errorMessage là các mã lỗi AI (AI_TIMEOUT, AI_UNAVAILABLE, AI_QUOTA_EXCEEDED,
                    AI_INVALID_RESPONSE, AI_REFUSED, NOT_A_RECIPE, VIDEO_NOT_READABLE, VIDEO_TOO_LONG,
                    EXTRACTION_BUSY, EXTRACTION_FAILED).
                    Các lỗi này chỉ xuất hiện trong job, POST vẫn trả 202.
                    Idempotent theo mediaId: gửi lại cùng mediaId khi job đang chạy hoặc đã SUCCEEDED (recipe còn tồn tại)
                    trả lại đúng job đó với reused = true, vẫn HTTP 202, không trừ điểm lần hai.
                    Job FAILED, hoặc recipe của job SUCCEEDED đã bị xoá, thì gửi lại sẽ tạo job mới (reused = false, trừ điểm lại).
                    Lỗi trả ngay trong request này, trước khi tạo job và trước khi trừ điểm:
                    EXTRACTION_NOT_CONFIGURED (503), CUSTOMER_PROFILE_NOT_FOUND (404), MEDIA_NOT_FOUND (404),
                    MEDIA_ACCESS_DENIED (403), MEDIA_NOT_VIDEO (400), UNSUPPORTED_VIDEO_TYPE (415),
                    VIDEO_TOO_LARGE (413, quá app.recipe-video-extraction.max-video-bytes, mặc định 100MB), VIDEO_NOT_READABLE (422).
                    Tạo job và trừ điểm cùng một transaction. Không đủ điểm: INSUFFICIENT_POINTS (402), không có job.
                    Hàng đợi đầy: EXTRACTION_BUSY (503) kèm header Retry-After (giây, mặc định 120); điểm được hoàn.
                    Job chờ trong hàng đợi quá app.recipe-video-extraction.queue-timeout (mặc định 30 phút, tính từ lúc tạo job)
                    bị đánh FAILED với EXTRACTION_BUSY và hoàn điểm.
                    Job chạy quá app.recipe-video-extraction.job-timeout (mặc định 30 phút, tính từ lúc bắt đầu chạy, không gồm
                    thời gian chờ) bị đánh FAILED với AI_TIMEOUT và hoàn điểm.
                    Video dài quá app.recipe-video-extraction.max-video-duration (mặc định 10 phút): job FAILED với VIDEO_TOO_LONG
                    và hoàn điểm. Thời lượng chỉ biết sau khi AI nhận file, nên POST vẫn trả 202; client nên tự chặn trước khi upload.
                    FAILED và hoàn điểm cùng một transaction: hoàn lỗi thì job chưa FAILED và được thử lại ở mốc trên.
                    Lưu recipe (status PERSONAL), recipe_steps, recipe_ingredients, recipe_tools.
                    Recipe xuất hiện trong GET /api/v1/recipes/search?recipeStatus=PERSONAL của chính customer đó.
                    Video không phải hướng dẫn làm bánh: job FAILED với NOT_A_RECIPE và không lưu recipe.
                    Category: tên trùng (không phân biệt hoa thường, có phân biệt dấu) với category có sẵn thì gắn category đó,
                    không thì gắn category "Khác".
                    Ingredient: so tên với ingredients và ingredient_aliases; Tool: so tên với tools; Unit: so tên với units và unit aliases.
                    So khớp cả bản PUBLISHED lẫn AI_GENERATED. Không khớp thì tạo ingredient/tool/unit mới với status AI_GENERATED
                    để staff duyệt; cùng một tên trong một video chỉ tạo một lần.
                    Nguyên liệu trùng tên được gộp thành một dòng. Lượng ở từng bước được đổi về đơn vị của nguyên liệu;
                    không đổi được thì quantity null và lượng gốc nằm ở note của nguyên liệu trong bước (vd "2 chén").
                    Tổng nguyên liệu: giữ số video nói; chỉ lấy các bước cộng lại khi video không nói tổng, hoặc tổng do AI
                    ước lượng còn các bước đều từ video. Không nói tổng mà có bước thiếu lượng thì để null.
                    prepTimeMinutes/cookTimeMinutes: tổng các bước PREPARATION/COOKING khi mọi bước đều có thời gian;
                    thiếu thì lấy số video nói, không có thì null.
                    quality.warnings: MISMATCH (tổng và các bước lệch, không có dung sai), UNIT_MISMATCH (đơn vị không quy đổi
                    được), MISSING (video không nói), ESTIMATED (AI ước lượng). Có cảnh báo thì recipe vẫn được lưu.
                    Trừ điểm loyalty theo app.loyalty.recipe-video-price (mặc định 5) khi tạo job mới.
                    Job FAILED vì AI lỗi (quá tải, timeout, kết quả không đọc được, recipe thiếu tên/nguyên liệu/bước) hoặc lưu thất bại thì hoàn điểm.
                    Job FAILED với AI_REFUSED (nội dung video bị chặn) hoặc NOT_A_RECIPE thì không hoàn điểm.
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
                    PENDING/PROCESSING: tiếp tục polling. SUCCEEDED: result có recipe + quality
                    (job tạo trước khi có tính năng này: quality không có summary, warnings rỗng)
                    (result null nếu recipe đã bị xoá). Dừng polling khi SUCCEEDED hoặc FAILED.
                    FAILED: errorCode/errorMessage; điểm đã được hoàn trừ khi lỗi là AI_REFUSED hoặc NOT_A_RECIPE.
                    """
    )
    public ApiResponse<RecipeVideoExtractionJobResponse> getJob(@PathVariable UUID jobId) {
        return ApiResponse.success(extractionService.getJob(jobId));
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/recipes/{recipeId}/quality")
    @Operation(
            summary = "Xem độ tin cậy và nguồn từng thông tin của recipe tạo từ video",
            description = """
                    Role CUSTOMER, chỉ chủ recipe. Trả summary, warnings và sources.
                    sources chỉ gồm: SERVINGS, INGREDIENT_QUANTITY (tổng), STEP_INSTRUCTION, STEP_DURATION và
                    STEP_INGREDIENT_QUANTITY (chỉ khi nguyên liệu dùng ở nhiều bước). Thông tin thiếu hoặc do hệ thống tự cộng
                    không nằm trong sources.
                    channel: SPEECH (giọng nói), ON_SCREEN_TEXT (chữ trên màn hình), VISUAL (nhìn thấy).
                    STEP_INSTRUCTION có channels, from, to; các field khác có evidence (tối đa 2, mỗi kênh một mục).
                    Mốc thời gian là mm:ss, do AI ghi nhận nên chỉ để tham khảo. Field null không được trả về.
                    Là bản ghi lúc tạo recipe, không cập nhật khi recipe được sửa; recipeIngredientId có thể không còn tồn tại
                    nếu recipe được cập nhật lại danh sách nguyên liệu.
                    Recipe tạo trước khi có tính năng này: hoặc không tạo từ video: không có summary, warnings và sources rỗng.
                    """
    )
    public ApiResponse<RecipeQualityResponse> quality(@PathVariable UUID recipeId) {
        return ApiResponse.success(extractionService.quality(recipeId));
    }
}
