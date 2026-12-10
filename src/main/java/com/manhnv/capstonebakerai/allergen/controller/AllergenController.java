package com.manhnv.capstonebakerai.allergen.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/allergens")
@RequiredArgsConstructor
@Tag(name = "AllergenController", description = "Danh sách chất gây dị ứng đang hoạt động, để Customer chọn và Baker Staff gắn cho nguyên liệu.")
public class AllergenController {

    private final AllergenService allergenService;

    @GetMapping
    @Operation(summary = "Lấy danh sách chất gây dị ứng đang hoạt động", description = "Chỉ trả về chất active=true, sắp xếp theo tên tăng dần. API yêu cầu access token; mọi vai trò đã đăng nhập đều gọi được.")
    public ApiResponse<List<AllergenResponse>> getActiveAllergens() {
        return ApiResponse.success(allergenService.getActiveAllergens());
    }
}
