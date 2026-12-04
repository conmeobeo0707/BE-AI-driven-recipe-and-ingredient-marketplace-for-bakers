package com.manhnv.capstonebakerai.cart.mapper;

import com.manhnv.capstonebakerai.cart.dto.response.CartItemResponse;
import com.manhnv.capstonebakerai.cart.entity.CartItem;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CartMapperTest {

    private final CartMapper mapper = new CartMapperImpl();

    @Test
    void toItemResponse_shouldMapProductFieldsAndState() {
        UUID productId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        Product product = new Product();
        product.setProductId(productId);
        product.setName("Bot mi");
        product.setImgUrl("https://img/bot-mi.png");
        product.setBrand("Meizan");
        ProductUnit unit = new ProductUnit();
        unit.setUnitId(unitId);
        unit.setUnitName("goi 1kg");
        unit.setWeightGram(1000);
        CartItem item = CartItem.builder().id(UUID.randomUUID()).product(product).uom(unit)
                .quantity(new BigDecimal("2")).build();
        CartMapper.ItemState state = new CartMapper.ItemState(new BigDecimal("30000"), new BigDecimal("10"),
                new BigDecimal("27000"), new BigDecimal("54000"), new BigDecimal("7"), true);

        CartItemResponse r = mapper.toItemResponse(item, state);

        assertThat(r.id()).isEqualTo(item.getId());
        assertThat(r.productId()).isEqualTo(productId);
        assertThat(r.imgUrl()).isEqualTo("https://img/bot-mi.png");
        assertThat(r.brand()).isEqualTo("Meizan");
        assertThat(r.productName()).isEqualTo("Bot mi");
        assertThat(r.uomId()).isEqualTo(unitId);
        assertThat(r.unitName()).isEqualTo("goi 1kg");
        assertThat(r.weightGram()).isEqualTo(1000);
        assertThat(r.quantity()).isEqualByComparingTo("2");
        assertThat(r.originalUnitPrice()).isEqualByComparingTo("30000");
        assertThat(r.discountPercent()).isEqualByComparingTo("10");
        assertThat(r.unitPrice()).isEqualByComparingTo("27000");
        assertThat(r.subtotal()).isEqualByComparingTo("54000");
        assertThat(r.availableQuantity()).isEqualByComparingTo("7");
        assertThat(r.purchasable()).isTrue();
    }
}
