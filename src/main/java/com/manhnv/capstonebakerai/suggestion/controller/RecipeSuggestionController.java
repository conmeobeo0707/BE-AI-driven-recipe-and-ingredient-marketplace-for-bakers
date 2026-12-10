package com.manhnv.capstonebakerai.suggestion.controller;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientCandidate;
import com.manhnv.capstonebakerai.catalog.service.IngredientLookupService;
import com.manhnv.capstonebakerai.suggestion.dto.IngredientImageRecognitionResponse;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionRequest;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionResponse;
import com.manhnv.capstonebakerai.suggestion.service.IngredientImageService;
import com.manhnv.capstonebakerai.suggestion.service.RecipeSuggestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/recipe-suggestions")
@RequiredArgsConstructor
@Tag(
        name = "RecipeSuggestionController",
        description = "Tìm recipe phù hợp với nguyên liệu Customer nhập."
)
public class RecipeSuggestionController {

    private final RecipeSuggestionService recipeSuggestionService;
    private final IngredientImageService ingredientImageService;
    private final IngredientLookupService lookupService;

    @GetMapping("/ingredients")
    @Operation(
            summary = "Tìm nguyên liệu",
            description = """
                    Chỉ CUSTOMER được gọi. Ô gợi ý khi customer gõ nguyên liệu, hoặc khi chọn lại món ảnh chưa matched;
                    người dùng tìm và chọn ingredientId rồi gửi sang POST /api/v1/recipe-suggestions.
                    keyword tùy chọn, tối đa 150 ký tự; bỏ trống để xem danh sách nguyên liệu theo tên,
                    khi đó matchType=null và similarity=0 vì không có so khớp.
                    limit mặc định 10, từ 1 đến 20. Tìm theo tên nguyên liệu và alias, kiểu EXACT, PARTIAL, FUZZY;
                    mỗi nguyên liệu chỉ xuất hiện một lần. similarity là điểm giống tên, không phải xác suất AI nhận diện đúng.
                    Fuzzy không tự gán nguyên liệu.
                    """
    )
    public ApiResponse<List<IngredientCandidate>> searchIngredients(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ApiResponse.success(lookupService.search(keyword, limit));
    }

    @PostMapping
    @Operation(
            summary = "Tìm recipe từ nguyên liệu đã chọn",
            description = """
                    Chỉ CUSTOMER được gọi. Không gọi AI.
                    Gửi MỘT trong hai (gửi cả hai trả 400):
                    - ingredientIds: 1 đến 20 UUID nguyên liệu, không kèm lượng (cách cũ). ID trùng được gộp.
                    - ingredients: 1 đến 20 phần tử {ingredientId, quantity, unitId}, lấy từ
                      GET /ingredients (gõ tay) hoặc kết quả /images/recognize (ảnh, đã có quantity/unitId nếu AI nhận ra).
                      quantity và unitId đi cùng nhau: cả hai có giá trị, hoặc cả hai null khi không biết lượng.
                      quantity > 0 và tối đa 100000; unitId là đơn vị đã publish (GET /api/v1/units);
                      không được trùng ingredientId. Sai trả 400 INVALID_INGREDIENT_AMOUNT / INVALID_INGREDIENT_SELECTION.
                    ID nguyên liệu không tồn tại trả 400. limit có thể bỏ qua, mặc định 3, tối đa 5.
                    Mỗi recipe có ingredients: trạng thái từng nguyên liệu của món, lượng theo đơn vị của recipe:
                    ENOUGH (đủ), NOT_ENOUGH (thiếu, xem shortageQuantity), UNKNOWN_QUANTITY (có nhưng không gửi lượng,
                    recipe không ghi lượng, hoặc đơn vị không so được), MISSING (chưa có).
                    Quy đổi: g/kg/mg/oz/lb với nhau, ml/l/muỗng/fl oz với nhau, đơn vị đếm (quả, cái...) chỉ khi trùng;
                    không đổi g sang ml.
                    fulfillment = trung bình điểm từng nguyên liệu (đủ hoặc không rõ lượng = 1, thiếu = có/cần, chưa có = 0);
                    recipe xếp theo fulfillment, rồi coverage = số loại có / tổng số loại. Không gửi lượng thì fulfillment = coverage.
                    batchRatio = số lần làm được món với lượng đang có (chỉ tính nguyên liệu so được lượng, làm tròn xuống),
                    possibleServings = servings x batchRatio; cả hai null khi không so được lượng nào
                    hoặc món còn nguyên liệu MISSING (chưa mua đủ loại thì chưa làm được mẻ nào).
                    Món thiếu lượng vẫn hiện, chỉ xếp sau.
                    Dị ứng chỉ cảnh báo, không ẩn món: mỗi recipe có allergens (chất trong món) và
                    myAllergenWarnings (chất trùng với dị ứng của customer); mỗi nguyên liệu đã chọn cũng có
                    allergens và myAllergenWarnings. Khi có chất trùng, warnings có thêm câu nhắc.
                    Ăn chay (có trứng sữa): vegetarianOnly true chỉ lấy món mà mọi nguyên liệu đều đã gắn VEGETARIAN
                    (món còn nguyên liệu chưa gắn bị loại; thà ít món còn hơn đưa món mặn), false lấy mọi món,
                    bỏ trống thì theo dietPreference trong hồ sơ. Response có vegetarianOnly (chế độ đã áp dụng);
                    mỗi recipe và mỗi nguyên liệu đã chọn có vegetarianStatus. Ở chế độ chay, chọn nguyên liệu
                    NON_VEGETARIAN thì warnings có câu nhắc.
                    """
    )
    public ApiResponse<RecipeSuggestionResponse> suggest(
            @Valid @RequestBody RecipeSuggestionRequest request
    ) {
        return ApiResponse.success(
                recipeSuggestionService.suggest(request)
        );
    }

    @PostMapping(
            value = "/images/recognize",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @Operation(
            summary = "Nhận diện nguyên liệu từ ảnh",
            description = """
                Chỉ CUSTOMER được gọi.
                Gửi multipart/form-data với field file.
                Hỗ trợ JPEG/PNG, tối đa 5 MB và 16 triệu pixel.
                Mỗi customer được nhận diện tối đa 5 ảnh/ngày (reset 0h giờ Việt Nam);
                hết lượt trả 429. remainingDailyQuota là số lượt còn lại trong ngày.
                Ảnh lỗi định dạng hoặc lỗi kết nối tới AI không bị trừ lượt.
                Mỗi lần nhận diện tốn điểm thưởng (giá xem ở GET /api/v1/customers/me/loyalty).
                Không đủ điểm trả 402 và không bị trừ lượt. AI lỗi, quá tải hoặc quá thời gian thì điểm được hoàn;
                AI từ chối ảnh hoặc không nhận ra nguyên liệu nào thì không hoàn.
                pointsCharged là số điểm vừa trừ, pointsBalance là số dư còn lại.
                Ảnh không được lưu lên R2.
                Kết quả có thể chưa chính xác; Customer kiểm tra, bỏ món nhầm,
                chọn lại món chưa matched (qua candidates hoặc GET /ingredients)
                rồi gửi các ingredientId sang POST /api/v1/recipe-suggestions.
                matched nghĩa là tên khớp đúng một nguyên liệu (theo tên hoặc alias).
                Item chưa matched có candidates để người dùng chọn ingredientId.
                Item matched có allergens của nguyên liệu và myAllergenWarnings (chất trùng với dị ứng của customer)
                để customer cân nhắc bỏ trước khi tìm recipe.
                Item matched cũng có vegetarianStatus của nguyên liệu (AI không phân loại chay; trạng thái do Baker Staff gắn)
                và notVegetarianWarning = true khi customer ăn chay mà nguyên liệu là NON_VEGETARIAN (chỉ cảnh báo).
                Định lượng: AI chỉ trả số khi đếm được (3 quả trứng) hoặc đọc được trên nhãn (500 g), không ước lượng bằng mắt.
                quantity là số lượng; unitId/unitName là đơn vị trong danh mục (GET /api/v1/units);
                quantityText là chữ gốc AI trả về (ví dụ "500 gram").
                Không nhận ra lượng thì cả 4 trường là null: customer đối chiếu với ảnh để tự nhập hoặc bỏ trống.
                Có quantity mà unitId null nghĩa là đơn vị không khớp danh mục: customer chọn lại đơn vị.
                Danh sách rỗng nghĩa là chưa nhận diện được nguyên liệu.
                """
    )
    public ApiResponse<IngredientImageRecognitionResponse> recognizeImage(
            @RequestPart("file") MultipartFile file
    ) {
        return ApiResponse.success(
                ingredientImageService.recognize(file)
        );
    }
}
