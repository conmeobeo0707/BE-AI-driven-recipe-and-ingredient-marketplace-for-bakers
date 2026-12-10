package com.manhnv.capstonebakerai.allergen.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.dto.SaveAllergenRequest;
import com.manhnv.capstonebakerai.allergen.dto.UpdateAllergenActiveRequest;
import com.manhnv.capstonebakerai.allergen.service.AllergenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/allergens")
@RequiredArgsConstructor
@Tag(name = "AdminAllergenController", description = "CRUD danh mục chất gây dị ứng dành cho ADMIN. Xóa là soft delete (active=false), không xóa vĩnh viễn khỏi database.")
public class AdminAllergenController {

    private final AllergenService allergenService;

    @GetMapping
    @Operation(summary = "Lấy tất cả chất gây dị ứng", description = "Trả về cả chất active và inactive, sắp xếp theo tên tăng dần.")
    public ApiResponse<List<AllergenResponse>> getAll() {
        return ApiResponse.success(allergenService.getAll());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Lấy chất gây dị ứng theo ID", description = "ID là UUID. Có thể lấy cả chất đang inactive.")
    public ApiResponse<AllergenResponse> getById(@Parameter(description = "UUID của chất gây dị ứng", required = true) @PathVariable UUID id) {
        return ApiResponse.success(allergenService.getById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tạo chất gây dị ứng", description = "name bắt buộc và tối đa 100 ký tự; description tùy chọn, tối đa 255 ký tự và có thể null. Chất mới mặc định active=true. Tên không phân biệt hoa thường và không được trùng.")
    public ApiResponse<AllergenResponse> create(@Valid @RequestBody SaveAllergenRequest request) {
        return ApiResponse.success(allergenService.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Cập nhật chất gây dị ứng", description = "Thay name và description theo request body. name bắt buộc; description có thể null để xóa mô tả. Trạng thái active không đổi qua API này.")
    public ApiResponse<AllergenResponse> update(
            @Parameter(description = "UUID của chất gây dị ứng cần cập nhật", required = true) @PathVariable UUID id,
            @Valid @RequestBody SaveAllergenRequest request
    ) {
        return ApiResponse.success(allergenService.update(id, request));
    }

    @PatchMapping("/{id}/active")
    @Operation(summary = "Bật hoặc tắt chất gây dị ứng", description = "Body cần active=true hoặc false. Chất inactive không xuất hiện trong danh sách public và Customer không thể chọn thêm; Customer đã chọn từ trước vẫn giữ được.")
    public ApiResponse<AllergenResponse> setActive(
            @Parameter(description = "UUID của chất gây dị ứng", required = true) @PathVariable UUID id,
            @Valid @RequestBody UpdateAllergenActiveRequest request
    ) {
        return ApiResponse.success(allergenService.setActive(id, request.active()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Ngừng sử dụng chất gây dị ứng", description = "Soft delete: đặt active=false và trả về chất sau khi cập nhật. Lựa chọn của Customer và liên kết với nguyên liệu không bị xóa.")
    public ApiResponse<AllergenResponse> deactivate(@Parameter(description = "UUID của chất gây dị ứng", required = true) @PathVariable UUID id) {
        return ApiResponse.success(allergenService.setActive(id, false));
    }
}
