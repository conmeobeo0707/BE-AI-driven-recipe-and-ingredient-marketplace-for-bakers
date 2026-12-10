package com.manhnv.capstonebakerai.customer.controller;

import com.manhnv.capstonebakerai.customer.dto.request.UpdateCustomerDietRequest;
import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.dto.response.CustomerProfileResponse;
import com.manhnv.capstonebakerai.customer.dto.request.UpdateCustomerAllergensRequest;
import com.manhnv.capstonebakerai.customer.dto.request.UpdateCustomerHobbiesRequest;
import com.manhnv.capstonebakerai.customer.dto.request.UpdateCustomerProfileRequest;
import com.manhnv.capstonebakerai.customer.service.CustomerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers/me")
@RequiredArgsConstructor
@Tag(name = "CustomerProfileController", description = "Hồ sơ bổ sung của Customer. Chỉ role CUSTOMER; cần access token Bearer.")
public class CustomerProfileController {

    private final CustomerProfileService customerProfileService;

    @GetMapping
    @Operation(summary = "Lấy hồ sơ Customer", description = "Trả về skillLevel, trạng thái emailVerified, hobbies, allergens và dietPreference hiện tại. skillLevel có thể null; hobbies và allergens luôn là danh sách, có thể rỗng.")
    public ApiResponse<CustomerProfileResponse> getProfile() {
        return ApiResponse.success(customerProfileService.getProfile(SecurityUtils.getCurrentUserId()));
    }

    @PutMapping
    @Operation(summary = "Cập nhật trình độ làm bánh", description = "Body gồm skillLevel: BEGINNER, INTERMEDIATE hoặc ADVANCED. Có thể truyền null để xóa skill level. Đây là cập nhật trường skill level, không thay đổi sở thích.")
    public ApiResponse<CustomerProfileResponse> updateProfile(
            @Valid @RequestBody UpdateCustomerProfileRequest request
    ) {
        return ApiResponse.success(customerProfileService.updateProfile(
                SecurityUtils.getCurrentUserId(), request));
    }

    @PutMapping("/hobbies")
    @Operation(summary = "Thay toàn bộ danh sách sở thích", description = "hobbyIds là tập UUID hobby Customer muốn có sau khi lưu. Gửi [] để xóa tất cả sở thích. Hobby mới thêm phải tồn tại và đang active, nếu không request bị từ chối (INVALID_HOBBY_SELECTION). Hobby đã chọn từ trước vẫn được giữ dù Admin đã tắt, để Customer giữ hoặc xóa sau. Hobbies hiện tại được thay hoàn toàn bằng danh sách mới.")
    public ApiResponse<CustomerProfileResponse> updateHobbies(
            @Valid @RequestBody UpdateCustomerHobbiesRequest request
    ) {
        return ApiResponse.success(customerProfileService.updateHobbies(
                SecurityUtils.getCurrentUserId(), request));
    }

    @PutMapping("/allergens")
    @Operation(summary = "Thay toàn bộ danh sách chất gây dị ứng", description = "allergenIds là tập UUID chất gây dị ứng Customer muốn có sau khi lưu (lấy từ GET /api/v1/allergens). Gửi [] để xóa tất cả; tối đa 20 chất, quá thì trả 400. Chất mới thêm phải tồn tại và đang active, nếu không request bị từ chối (INVALID_ALLERGEN_SELECTION). Chất đã chọn từ trước vẫn được giữ dù Admin đã tắt. Danh sách hiện tại được thay hoàn toàn bằng danh sách mới; gợi ý công thức sẽ bỏ các món chứa những chất này.")
    public ApiResponse<CustomerProfileResponse> updateAllergens(
            @Valid @RequestBody UpdateCustomerAllergensRequest request
    ) {
        return ApiResponse.success(customerProfileService.updateAllergens(
                SecurityUtils.getCurrentUserId(), request));
    }

    @PutMapping("/diet")
    @Operation(summary = "Cập nhật chế độ ăn", description = "dietPreference: NONE hoặc LACTO_OVO_VEGETARIAN (chay có trứng sữa). Khi ăn chay, gợi ý cá nhân chỉ đưa món mà mọi nguyên liệu đều đã được gắn VEGETARIAN; gợi ý theo nguyên liệu mặc định cũng chỉ lấy món chay. Thiếu dietPreference trả 400.")
    public ApiResponse<CustomerProfileResponse> updateDiet(
            @Valid @RequestBody UpdateCustomerDietRequest request
    ) {
        return ApiResponse.success(customerProfileService.updateDiet(
                SecurityUtils.getCurrentUserId(), request));
    }
}
