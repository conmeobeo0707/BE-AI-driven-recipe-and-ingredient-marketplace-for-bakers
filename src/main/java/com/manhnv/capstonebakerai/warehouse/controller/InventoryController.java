package com.manhnv.capstonebakerai.warehouse.controller;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.product.service.ProductService;
import com.manhnv.capstonebakerai.warehouse.dto.StockLotResponse;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.service.InventoryService;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;
import org.springframework.validation.annotation.Validated;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@RestController @RequestMapping("/api/warehouse/inventory") @Validated
public class InventoryController {
    private final ProductService products; private final StockLotRepository lots;
    private final InventoryService inventory;
    public InventoryController(ProductService products, StockLotRepository lots, InventoryService inventory){this.products=products;this.lots=lots;this.inventory=inventory;}
    @Operation(summary = "Tìm lô còn hàng (STORAGE/EXPIRED), có phân trang",
            description = "Lọc theo productId, keyword (lotCode) và expiry (ALL|EXPIRED|EXPIRING trong 30 ngày). "
                    + "Mặc định sắp theo expiryDate rồi lotId, 20 lô mỗi trang. Mỗi lô có thêm productName "
                    + "(null khi sản phẩm không còn tồn tại).")
    @GetMapping("/lots/search")
    public ApiResponse<Page<StockLotResponse>> searchLots(
            @RequestParam(required=false) UUID productId,
            @RequestParam(defaultValue="") @Size(max=100) String keyword,
            @RequestParam(defaultValue="ALL") @Pattern(regexp="ALL|EXPIRED|EXPIRING") String expiry,
            @PageableDefault(size=20, sort={"expiryDate", "lotId"}) Pageable pageable) {
        if (productId != null) products.getInventoryProduct(productId);
        String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        LocalDate today = VnTime.today();
        Specification<StockLot> specification = (root, query, cb) -> {
            List<Predicate> filters = new ArrayList<>();
            filters.add(root.get("status").in(LotStatus.STORAGE, LotStatus.EXPIRED));
            filters.add(cb.greaterThan(root.<BigDecimal>get("currentQuantity"), BigDecimal.ZERO));
            filters.add(cb.like(cb.lower(root.get("lotCode")), pattern, '!'));
            if (productId != null) filters.add(cb.equal(root.get("productId"), productId));
            if ("EXPIRED".equals(expiry)) filters.add(cb.lessThan(root.get("expiryDate"), today));
            if ("EXPIRING".equals(expiry)) filters.add(cb.between(root.get("expiryDate"), today, today.plusDays(30)));
            return cb.and(filters.toArray(Predicate[]::new));
        };
        return ApiResponse.success(inventory.withProductNames(lots.findAll(specification, pageable)));
    }
    @GetMapping("/lots")
    public ApiResponse<List<StockLot>> lots(@RequestParam UUID productId, @RequestParam(defaultValue = "false") boolean includeHistorical) {
        products.getInventoryProduct(productId);
        return ApiResponse.success(includeHistorical
                ? lots.findByProductIdOrderByExpiryDateAscCreatedAtAsc(productId)
                : lots.findPositiveLotsByProduct(productId, List.of(LotStatus.STORAGE, LotStatus.EXPIRED)));
    }
    private static final int MIN_EXPIRING_LOT_LIMIT = 1;
    private static final int MAX_EXPIRING_LOT_LIMIT = 100;
    @Operation(summary = "Lô STORAGE còn hàng sắp hết hạn",
            description = "Sắp theo expiryDate tăng dần, rồi createdAt, rồi lotId. Mỗi lô có thêm productName "
                    + "(null khi sản phẩm không còn tồn tại).")
    @GetMapping("/expiring-lots")
    public ApiResponse<List<StockLotResponse>> expiring(
            @Parameter(description = "Số ngày tính từ hôm nay (0–3650)")
            @RequestParam(defaultValue="30") @Min(0) @Max(3650) int withinDays,
            @Parameter(description = "Số lô tối đa trả về (1–100). Không truyền thì trả đủ.")
            @RequestParam(required=false) @Min(MIN_EXPIRING_LOT_LIMIT) @Max(MAX_EXPIRING_LOT_LIMIT) Integer limit){
        return ApiResponse.success(inventory.getExpiringLots(withinDays, limit));
    }
    @Operation(summary = "Lô còn hàng đã quá hạn",
            description = "Lô STORAGE/EXPIRED còn hàng có expiryDate trước hôm nay, sắp theo expiryDate tăng dần, "
                    + "rồi createdAt, rồi lotId. Mỗi lô có thêm productName (null khi sản phẩm không còn tồn tại).")
    @GetMapping("/expired-lots")
    public ApiResponse<List<StockLotResponse>> expired(){
        return ApiResponse.success(inventory.getExpiredLots());
    }
}
