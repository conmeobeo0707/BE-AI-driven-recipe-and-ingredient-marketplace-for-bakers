package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.dto.response.ContentGapResponse;
import com.manhnv.capstonebakerai.report.dto.response.RatingSummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipeEngagementResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipePerformanceResponse;
import com.manhnv.capstonebakerai.report.dto.response.VideoCostResponse;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;
import com.manhnv.capstonebakerai.report.service.BakerDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/recipes/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'BAKER_STAFF')")
@Tag(name = "BakerDashboardController", description = "Số liệu cho dashboard BAKER_STAFF. ADMIN, MANAGER và BAKER_STAFF được gọi.")
public class BakerDashboardController {

    private final BakerDashboardService service;

    @GetMapping("/todo")
    @Operation(
            summary = "Lấy số việc cần làm với công thức",
            description = """
                    Snapshot tại thời điểm gọi. Luôn trả đủ 7 key theo thứ tự dưới đây, không có việc thì count = 0.
                    scope = MINE (mặc định): công thức do người đang đăng nhập tạo. scope = ALL: mọi công thức do nhân viên tạo, \
                    không gồm công thức PERSONAL của khách.
                    - UNANSWERED_COMMENT: bình luận gốc của khách trên công thức PUBLISHED, chưa có nhân viên nào trả lời.
                    - INGREDIENT_APPROVAL, TOOL_APPROVAL, UNIT_APPROVAL: mục AI_GENERATED chờ duyệt (không phụ thuộc scope).
                    - VEGETARIAN_TAG: nguyên liệu chưa gắn nhãn chay, đang dùng trong công thức PUBLISHED (không phụ thuộc scope).
                    - VIDEO_FAILED: công thức có lần tạo video gần nhất bị lỗi.
                    - STALE_DRAFT: bản nháp tạo quá 7 ngày.
                    """
    )
    public ApiResponse<BakerTodoResponse> getTodo(@RequestParam(defaultValue = "MINE") DashboardScope scope) {
        return ApiResponse.success(service.getTodo(SecurityUtils.getCurrentUserId(), scope));
    }

    @GetMapping("/engagement")
    @Operation(
            summary = "Lấy lượt xem và lượt lưu công thức theo ngày",
            description = """
                    from, to là ngày theo giờ Việt Nam, tính cả hai đầu; bỏ trống thì lấy 30 ngày gần nhất. \
                    points có đủ mọi ngày, ngày trống trả 0. Tối đa 366 ngày, dài hơn hoặc from sau to trả 400.
                    scope: như API todo.
                    - totals.viewers: số khách không trùng đã xem trong kỳ.
                    - bookmarks: số lần bấm lưu, gồm cả lần đã bỏ lưu sau đó.
                    Không khớp viewCount của công thức: số này gộp các lần xem trong 30 phút và chỉ có khi client gọi API ghi lượt xem.
                    """
    )
    public ApiResponse<RecipeEngagementResponse> getEngagement(
            @RequestParam(defaultValue = "MINE") DashboardScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getEngagement(SecurityUtils.getCurrentUserId(), scope, from, to));
    }

    @GetMapping("/recipe-performance")
    @Operation(
            summary = "Lấy hiệu quả từng công thức",
            description = """
                    Công thức PUBLISHED có khách xem trong kỳ, xếp theo số khách xem giảm dần. \
                    from, to như API engagement. limit từ 1 đến 50, mặc định 20. scope: như API todo.
                    - viewers: số khách đã xem. savers: số khách trong nhóm đó có bấm lưu trong kỳ.
                    - saveRate: savers / viewers, đơn vị %; null khi có dưới 10 khách xem, vì tỷ lệ chưa đáng tin.
                    - averageRating, ratingCount: đánh giá hiện tại, không theo kỳ; chưa có đánh giá thì cả hai là 0.
                    """
    )
    public ApiResponse<RecipePerformanceResponse> getPerformance(
            @RequestParam(defaultValue = "MINE") DashboardScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "20") @Min(1) @Max(DashboardThresholds.RECIPE_PERFORMANCE_MAX_LIMIT) int limit) {
        return ApiResponse.success(
                service.getPerformance(SecurityUtils.getCurrentUserId(), scope, from, to, limit));
    }

    @GetMapping("/rating-summary")
    @Operation(
            summary = "Lấy phân bố điểm đánh giá và công thức điểm thấp",
            description = """
                    Tính trên đánh giá hiện tại của công thức PUBLISHED. scope: như API todo.
                    - distribution: luôn đủ 5 phần tử, từ 1 đến 5 sao.
                    - lowRated: tối đa 20 công thức có điểm trung bình dưới 3.5 và từ 3 đánh giá trở lên, điểm thấp nhất trước.
                    """
    )
    public ApiResponse<RatingSummaryResponse> getRatingSummary(
            @RequestParam(defaultValue = "MINE") DashboardScope scope) {
        return ApiResponse.success(service.getRatingSummary(SecurityUtils.getCurrentUserId(), scope));
    }

    @GetMapping("/content-gap")
    @Operation(
            summary = "Lấy gợi ý nên viết thêm loại công thức nào",
            description = """
                    Luôn tính trên mọi công thức PUBLISHED của nhân viên, không có scope.
                    - categories: số công thức và lượt xem trong 90 ngày theo danh mục, xếp theo viewsPerRecipe giảm dần. \
                    viewsPerRecipe cao mà recipes ít là loại nên viết thêm. id và name null là công thức chưa có danh mục.
                    - customersBySkill: BEGINNER, INTERMEDIATE, ADVANCED, UNKNOWN (khách chưa khai báo trình độ).
                    - recipesByDifficulty: EASY, MEDIUM, HARD.
                    """
    )
    public ApiResponse<ContentGapResponse> getContentGap() {
        return ApiResponse.success(service.getContentGap());
    }

    @GetMapping("/video-costs")
    @Operation(
            summary = "Lấy chi phí tạo video AI",
            description = """
                    Credit Shotstack đã tốn cho video công thức, ước tính theo báo giá của Shotstack, có từ khi bật tính năng này. \
                    from, to như API engagement. limit từ 1 đến 100, mặc định 20.
                    scope = MINE (mặc định): video do người đang đăng nhập yêu cầu tạo. scope = ALL: mọi video.
                    - totals: credits gồm clipCredits (clip AI mới), voiceCredits (giọng đọc), renderCredits (render). \
                    libraryCredits: phần của clip làm cho thư viện chung, không thuộc video nào, đã nằm trong clipCredits, \
                    chỉ có ở scope ALL. averageCredits: trung bình mỗi video, không tính libraryCredits; null khi chưa có video.
                    - newClips, reusedClips: số clip phải tạo mới và số clip dùng lại miễn phí.
                    - unknownItems: số khoản không lấy được giá, đang tính là 0 trong tổng.
                    - points: đủ mọi ngày, ngày trống trả 0.
                    - videos: tốn nhất trước. Video huỷ hoặc lỗi vẫn tính phần đã tạo. status null khi công thức đã bị xoá.
                    """
    )
    public ApiResponse<VideoCostResponse> getVideoCosts(
            @RequestParam(defaultValue = "MINE") DashboardScope scope,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "20") @Min(1) @Max(DashboardThresholds.VIDEO_COST_MAX_LIMIT) int limit) {
        return ApiResponse.success(service.getVideoCosts(SecurityUtils.getCurrentUserId(), scope, from, to, limit));
    }
}
