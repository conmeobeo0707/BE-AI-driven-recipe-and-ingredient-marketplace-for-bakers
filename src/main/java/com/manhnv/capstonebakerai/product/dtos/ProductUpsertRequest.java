package com.manhnv.capstonebakerai.product.dtos;

import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ProductUpsertRequest(
        @NotBlank @Size(max = 100) String sku,
        @NotBlank @Size(max = 255) String name,
        String description,
        UUID categoryId,
        String imgUrl,
        @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal discountPercent,
        String storageGuide,
        @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal minStock,
        @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal maxStock,
        ProductStatus status,
        @Size(max = 255) String brand,
        Boolean combo,
        @jakarta.validation.Valid List<@jakarta.validation.Valid ProductUnitRequest> units,
        @jakarta.validation.Valid List<@jakarta.validation.Valid ComboItemRequest> comboItems,
        ExpiryDiscountConfig expiryDiscount,
        List<WholesaleDiscountTier> wholesaleDiscountTiers) {
    public ProductUpsertRequest(String sku, String name, String description, UUID categoryId, String imgUrl,
            BigDecimal discountPercent, String storageGuide, BigDecimal minStock, BigDecimal maxStock,
            ProductStatus status, String brand, Boolean combo, List<ProductUnitRequest> units,
            List<ComboItemRequest> comboItems) {
        this(sku, name, description, categoryId, imgUrl, discountPercent, storageGuide, minStock,
                maxStock, status, brand, combo, units, comboItems, null, null);
    }
}
