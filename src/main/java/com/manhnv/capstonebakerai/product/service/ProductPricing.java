package com.manhnv.capstonebakerai.product.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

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
}
