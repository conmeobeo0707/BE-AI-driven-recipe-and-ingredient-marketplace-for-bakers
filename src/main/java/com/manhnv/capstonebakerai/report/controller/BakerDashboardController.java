package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;
import com.manhnv.capstonebakerai.report.service.BakerDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
}
