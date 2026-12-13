package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiConversionResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiUsageResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse;
import com.manhnv.capstonebakerai.report.service.AdminAiDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "AdminAiDashboardController", description = "Số liệu về AI cho dashboard ADMIN. Chỉ ADMIN được gọi. "
        + "from, to là ngày theo giờ Việt Nam, tính cả hai đầu; bỏ trống thì lấy 30 ngày gần nhất. from sau to trả 400.")
public class AdminAiDashboardController {

    private final AdminAiDashboardService service;

    @GetMapping("/ai-usage")
    @Operation(
            summary = "Lấy lượt dùng AI theo ngày",
            description = """
                    points có đủ mọi ngày trong kỳ, ngày không có lượt nào trả 0. Tối đa 366 ngày, dài hơn trả 400.
                    - ingredientImage, recipeVideo: lượt khách nhận diện ảnh, trích công thức từ video; gồm cả lượt bị lỗi.
                    - totals.aiCustomers: số khách không trùng đã dùng AI trong kỳ.
                    - totals.activeCustomers: số khách không trùng có đăng nhập, làm mới phiên hoặc dùng AI trong kỳ.
                    - totals.adoptionRate: aiCustomers / activeCustomers, đơn vị %; null khi không có khách hoạt động.
                    Không gồm lượt bị chặn vì thiếu điểm hoặc hết hạn mức ngày, vì các lượt này không được lưu.
                    """
    )
    public ApiResponse<AiUsageResponse> getUsage(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getUsage(from, to));
    }

    @GetMapping("/ai-reliability")
    @Operation(
            summary = "Lấy tỷ lệ thành công và nguyên nhân lỗi của AI",
            description = """
                    features luôn có 2 phần tử: RECIPE_VIDEO rồi INGREDIENT_IMAGE.
                    - successRate: đơn vị %, null khi không có lượt nào hoàn tất. Không tính video đang xử lý.
                    - medianSeconds: thời gian xử lý trung vị của video thành công; luôn null với INGREDIENT_IMAGE.
                    - errors.group: CAPACITY (hết quota, quá tải), SYSTEM (lỗi AI hoặc hệ thống), \
                    INPUT (video không phù hợp), UNKNOWN (không rõ nguyên nhân).
                    INGREDIENT_IMAGE chưa lưu nguyên nhân nên mọi lỗi là UNKNOWN với code = null. \
                    Ảnh bị AI từ chối không được hoàn điểm nên đang được tính là thành công.
                    """
    )
    public ApiResponse<AiReliabilityResponse> getReliability(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getReliability(from, to));
    }

    @GetMapping("/ai-conversion")
    @Operation(
            summary = "Lấy tỷ lệ khách mua hàng sau khi dùng AI",
            description = """
                    - aiCustomers: khách có lượt AI không bị lỗi trong kỳ, và lượt đó đã qua ít nhất windowDays ngày. \
                    Lượt mới hơn chưa được tính, nên kỳ chỉ gồm vài ngày gần nhất sẽ ra 0.
                    - purchasedCustomers: khách trong nhóm đó có đơn đặt trong windowDays ngày sau lượt AI và đã giao xong \
                    (không tính đơn giao bù).
                    - conversionRate: đơn vị %, null khi aiCustomers = 0.
                    Nên hiện số khách cạnh tỷ lệ. Đây là tương quan, chưa chứng minh AI khiến khách mua.
                    """
    )
    public ApiResponse<AiConversionResponse> getConversion(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getConversion(from, to));
    }

    @GetMapping("/recommendation-performance")
    @Operation(
            summary = "Lấy hiệu quả gợi ý công thức và so sánh các model",
            description = """
                    points có đủ mọi ngày trong kỳ, ngày trống trả 0. Tối đa 366 ngày, dài hơn trả 400.
                    - views, bookmarks: recommended là số lượt đến từ danh sách gợi ý (có recommId), total là tổng số lượt. \
                    Đây là tỷ trọng, không phải CTR, vì hệ thống không lưu số lần hiển thị gợi ý.
                    - models: mọi lần huấn luyện, mới nhất trước, không phụ thuộc from, to. \
                    Chỉ so baseline, defaults và trained trong cùng một version, vì mỗi version được chấm trên dữ liệu \
                    tại lúc huấn luyện. testCustomers nhỏ thì điểm số kém tin cậy.
                    """
    )
    public ApiResponse<RecommendationPerformanceResponse> getRecommendationPerformance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.success(service.getRecommendationPerformance(from, to));
    }
}
