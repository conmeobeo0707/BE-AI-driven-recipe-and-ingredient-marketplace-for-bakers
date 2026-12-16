package com.manhnv.capstonebakerai.cart.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record CartItemResponse(
        UUID id,
        UUID productId,
        String productName,
        String imgUrl,
        String brand,
        UUID uomId,
        String unitName,
        @Schema(description = "Khối lượng của một đơn vị bán, tính bằng gram")
        Integer weightGram,
        @Schema(description = "Giá bán của đơn vị trước khi trừ giảm giá")
        BigDecimal originalUnitPrice,
        @Schema(description = "Phần trăm giảm giá của sản phẩm, 0 nếu không giảm")
        BigDecimal discountPercent,
        @Schema(description = "Giá sau giảm giá, cùng công thức với lúc tạo đơn hàng")
        BigDecimal unitPrice,
        BigDecimal quantity,
        @Schema(description = "Tổng tiền, bao gồm phần được giảm giá theo hạn sử dụng")
        BigDecimal subtotal,
        @Schema(description = "Số lượng tối đa còn mua được theo đơn vị này")
        BigDecimal availableQuantity,
        @Schema(description = "false nếu sản phẩm/đơn vị đã ngừng bán hoặc không đủ hàng cho quantity hiện tại")
        boolean purchasable,
        LocalDateTime addedAt,
        BigDecimal expiryDiscountQuantity,
        BigDecimal expiryDiscountUnitPrice) {
}
