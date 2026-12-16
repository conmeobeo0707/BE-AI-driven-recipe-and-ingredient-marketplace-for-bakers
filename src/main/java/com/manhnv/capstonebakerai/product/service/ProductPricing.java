package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.UUID;

/**
 * Giá bán thực tế của một đơn vị sau khi trừ discountPercent của sản phẩm.
 * Giỏ hàng và đơn hàng phải dùng chung công thức này để giá hiển thị khớp giá tính tiền.
 */
public final class ProductPricing {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ProductPricing() {
    }

    public static BigDecimal discountedUnitPrice(BigDecimal sellingPrice, BigDecimal discountPercent) {
        BigDecimal discount = discountPercent != null ? discountPercent : BigDecimal.ZERO;
        return sellingPrice
                .multiply(HUNDRED.subtract(discount))
                .divide(HUNDRED, 0, RoundingMode.HALF_UP);
    }

    public static BigDecimal expiryDiscountUnitPrice(Product product, ProductUnit unit) {
        if (!product.hasExpiryDiscount() || unit.getSellingPrice() == null) return null;
        BigDecimal regularPrice = discountedUnitPrice(unit.getSellingPrice(), product.getDiscountPercent());
        return expiryDiscountUnitPrice(product, unit, regularPrice);
    }

    public static BigDecimal expiryDiscountUnitPrice(Product product, ProductUnit unit, BigDecimal regularPrice) {
        if (!product.hasExpiryDiscount() || unit.getSellingPrice() == null) return null;
        BigDecimal expiryPrice = discountedUnitPrice(unit.getSellingPrice(), product.getExpiryDiscountPercent());
        return expiryPrice.compareTo(regularPrice) < 0 ? expiryPrice : null;
    }

    public static BigDecimal takeDiscountedQuantity(Map<UUID, BigDecimal> remaining, UUID productId,
            BigDecimal conversionFactor, BigDecimal requestedQuantity) {
        BigDecimal available = remaining.getOrDefault(productId, BigDecimal.ZERO);
        BigDecimal quantity = available.divide(conversionFactor, 0, RoundingMode.DOWN)
                .min(requestedQuantity.setScale(0, RoundingMode.DOWN));
        remaining.put(productId, available.subtract(quantity.multiply(conversionFactor)));
        return quantity;
    }

    public static BigDecimal lineTotal(BigDecimal regularPrice, BigDecimal expiryPrice,
            BigDecimal quantity, BigDecimal discountedQuantity) {
        BigDecimal total = regularPrice.multiply(quantity);
        return discountedQuantity.signum() == 0 ? total
                : total.subtract(regularPrice.subtract(expiryPrice).multiply(discountedQuantity));
    }
}
