package com.manhnv.capstonebakerai.cart.mapper;

import com.manhnv.capstonebakerai.cart.dto.response.CartItemResponse;
import com.manhnv.capstonebakerai.cart.entity.CartItem;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.math.BigDecimal;

@Mapper(componentModel = "spring")
public interface CartMapper {

    /** Giá và tình trạng còn hàng do service tính, mapper chỉ ghép vào response. */
    record ItemState(BigDecimal originalUnitPrice, BigDecimal discountPercent, BigDecimal unitPrice,
                     BigDecimal subtotal, BigDecimal availableQuantity, boolean purchasable,
                     BigDecimal expiryDiscountQuantity, BigDecimal expiryDiscountUnitPrice) {
        public ItemState(BigDecimal originalUnitPrice, BigDecimal discountPercent, BigDecimal unitPrice,
                BigDecimal subtotal, BigDecimal availableQuantity, boolean purchasable) {
            this(originalUnitPrice, discountPercent, unitPrice, subtotal, availableQuantity, purchasable,
                    BigDecimal.ZERO, null);
        }
    }

    @Mapping(target = "id", source = "item.id")
    @Mapping(target = "productId", source = "item.product.productId")
    @Mapping(target = "productName", source = "item.product.name")
    @Mapping(target = "imgUrl", source = "item.product.imgUrl")
    @Mapping(target = "brand", source = "item.product.brand")
    @Mapping(target = "uomId", source = "item.uom.unitId")
    @Mapping(target = "unitName", source = "item.uom.unitName")
    @Mapping(target = "weightGram", source = "item.uom.weightGram")
    @Mapping(target = "quantity", source = "item.quantity")
    @Mapping(target = "addedAt", source = "item.addedAt")
    @Mapping(target = "originalUnitPrice", source = "state.originalUnitPrice")
    @Mapping(target = "discountPercent", source = "state.discountPercent")
    @Mapping(target = "unitPrice", source = "state.unitPrice")
    @Mapping(target = "subtotal", source = "state.subtotal")
    @Mapping(target = "availableQuantity", source = "state.availableQuantity")
    @Mapping(target = "purchasable", source = "state.purchasable")
    @Mapping(target = "expiryDiscountQuantity", source = "state.expiryDiscountQuantity")
    @Mapping(target = "expiryDiscountUnitPrice", source = "state.expiryDiscountUnitPrice")
    CartItemResponse toItemResponse(CartItem item, ItemState state);
}
