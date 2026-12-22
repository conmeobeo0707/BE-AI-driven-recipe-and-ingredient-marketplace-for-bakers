package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.product.dtos.InventoryProduct;
import com.manhnv.capstonebakerai.product.dtos.InventoryUnit;
import com.manhnv.capstonebakerai.product.service.ProductService;
import com.manhnv.capstonebakerai.warehouse.exception.WarehouseErrorCode;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StocktakeItemRepository;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
class WarehouseSupport {
    private final ProductService products;
    private final StocktakeItemRepository stocktakes;
    private final StockLotRepository lots;

    WarehouseSupport(ProductService products, StocktakeItemRepository stocktakes, StockLotRepository lots) {
        this.products = products; this.stocktakes = stocktakes; this.lots = lots;
    }
    InventoryProduct product(UUID id) {
        InventoryProduct product=products.getInventoryProduct(id);
        if (product.combo()) throw new AppException(WarehouseErrorCode.COMBO_NOT_STOCKABLE);
        return product;
    }
    InventoryUnit unit(UUID productId, UUID unitId) {
        InventoryUnit inventoryUnit=products.getActiveInventoryUnit(productId,unitId);
        if (inventoryUnit.conversionFactor() == null || inventoryUnit.conversionFactor().signum() <= 0)
            throw new AppException(WarehouseErrorCode.PRODUCT_UNIT_CONVERSION_INVALID);
        return inventoryUnit;
    }
    InventoryUnit baseUnit(UUID productId) {
        return products.getActiveBaseInventoryUnit(productId);
    }
    List<InventoryProduct> lockProducts(Collection<UUID> ids) {
        List<InventoryProduct> locked=products.lockInventoryProducts(ids);
        if(locked.stream().anyMatch(InventoryProduct::combo))throw new AppException(WarehouseErrorCode.COMBO_NOT_STOCKABLE);
        return locked;
    }
    void adjustStock(Map<UUID, java.math.BigDecimal> deltas) { products.adjustInventoryStock(deltas); }
    void refreshProductStatuses(Collection<UUID> ids) { products.refreshStatuses(ids); }
    void ensureLotsNotInDraftStocktake(Collection<UUID> lotIds) {
        for(UUID lotId:lotIds) if(stocktakes.hasDraftStocktakeForLot(lotId))
            throw error(WarehouseErrorCode.LOT_LOCKED_BY_STOCKTAKE, lotData(lotId, lots.findById(lotId).orElse(null)));
    }
    boolean isLotInDraftStocktake(UUID lotId) { return stocktakes.hasUnreviewedStocktakeForLot(lotId); }
    static boolean hasRole(String role) {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }
    static void requireRole(String role) {
        if (!hasRole(role)) throw new AppException(WarehouseErrorCode.FORBIDDEN);
    }
    static void requireWarehouseUser() {
        if (!hasRole("MANAGER")) requireRole("STAFF");
    }
    static AppException error(WarehouseErrorCode code, Map<String, Object> data) {
        return new AppException(code, code.getMessage(), data);
    }
    static Map<String, Object> productData(UUID productId, InventoryProduct product) {
        Map<String, Object> data = new HashMap<>();
        data.put("productId", productId);
        if (product != null && product.productName() != null) data.put("productName", product.productName());
        return data;
    }
    static Map<String, Object> lotData(UUID lotId, StockLot lot) {
        Map<String, Object> data = new HashMap<>();
        data.put("lotId", lotId);
        if (lot != null && lot.getLotCode() != null) data.put("lotCode", lot.getLotCode());
        return data;
    }
    static AppException error(String message) { return new AppException(WarehouseErrorCode.INVALID_REQUEST, message); }
    static java.math.BigDecimal money(java.math.BigDecimal value) { return value.setScale(2, java.math.RoundingMode.HALF_UP); }
    static String code(String prefix) { return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT); }
}
