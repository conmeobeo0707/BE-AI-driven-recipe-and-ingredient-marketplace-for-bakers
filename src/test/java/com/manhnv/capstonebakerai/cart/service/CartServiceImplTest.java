package com.manhnv.capstonebakerai.cart.service;

import com.manhnv.capstonebakerai.cart.dto.request.AddCartItemRequest;
import com.manhnv.capstonebakerai.cart.dto.request.RemoveCartItemsRequest;
import com.manhnv.capstonebakerai.cart.dto.request.UpdateCartItemQuantityRequest;
import com.manhnv.capstonebakerai.cart.dto.response.CartItemResponse;
import com.manhnv.capstonebakerai.cart.dto.response.CartResponse;
import com.manhnv.capstonebakerai.cart.entity.Cart;
import com.manhnv.capstonebakerai.cart.entity.CartItem;
import com.manhnv.capstonebakerai.cart.exception.CartErrorCode;
import com.manhnv.capstonebakerai.cart.mapper.CartMapper;
import com.manhnv.capstonebakerai.cart.repository.CartItemRepository;
import com.manhnv.capstonebakerai.cart.repository.CartRepository;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.product.dtos.ProductResponse;
import com.manhnv.capstonebakerai.product.dtos.ProductUnitResponse;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductUnitRepository;
import com.manhnv.capstonebakerai.product.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class CartServiceImplTest {

    @Mock CartRepository cartRepository;
    @Mock CartItemRepository cartItemRepository;
    @Mock ProductRepository productRepository;
    @Mock ProductUnitRepository productUnitRepository;
    @Mock ProductService productService;
    @Mock CartMapper cartMapper;

    @InjectMocks CartServiceImpl cartService;

    private final UUID userId = UUID.randomUUID();
    private final UUID cartId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();
    private final UUID unitId = UUID.randomUUID();

    private Cart cart;
    private Product product;
    private ProductUnit unit;

    @BeforeEach
    void setUp() {
        cart = mock(Cart.class);
        product = mock(Product.class);
        unit = mock(ProductUnit.class);
    }

    private void stubAvailability(String saleableQuantity) {
        when(unit.getStatus()).thenReturn(UnitStatus.ACTIVE);
        when(unit.getWeightGram()).thenReturn(5000);
        when(unit.getConversionFactor()).thenReturn(new BigDecimal("5"));
        ProductResponse availability = mock(ProductResponse.class);
        when(availability.saleableQuantity()).thenReturn(new BigDecimal(saleableQuantity));
        when(productService.get(productId)).thenReturn(availability);
    }

    /** CartItem thật với product/unit mock, đủ để buildResponse tính giá và tồn kho. */
    private CartItem pricedItem(String sellingPrice, String discountPercent, String quantity,
                                ProductStatus status, String saleableQuantity) {
        Product p = mock(Product.class);
        ProductUnit u = mock(ProductUnit.class);
        UUID pid = UUID.randomUUID();
        UUID uid = UUID.randomUUID();
        lenient().when(p.getProductId()).thenReturn(pid);
        lenient().when(p.getDiscountPercent()).thenReturn(new BigDecimal(discountPercent));
        lenient().when(p.getStatus()).thenReturn(status);
        lenient().when(u.getUnitId()).thenReturn(uid);
        lenient().when(u.getProductId()).thenReturn(pid);
        lenient().when(u.getSellingPrice()).thenReturn(new BigDecimal(sellingPrice));
        lenient().when(u.isSale()).thenReturn(true);
        lenient().when(u.getStatus()).thenReturn(UnitStatus.ACTIVE);
        lenient().when(u.getWeightGram()).thenReturn(500);
        lenient().when(u.getConversionFactor()).thenReturn(BigDecimal.ONE);
        ProductResponse stock = mock(ProductResponse.class);
        lenient().when(stock.saleableQuantity()).thenReturn(new BigDecimal(saleableQuantity));
        lenient().when(stock.units()).thenReturn(List.of(new ProductUnitResponse(uid, "goi", BigDecimal.ONE,
                true, true, new BigDecimal(sellingPrice), UnitStatus.ACTIVE, 500, new BigDecimal(saleableQuantity))));
        lenient().when(productService.get(pid)).thenReturn(stock);
        return CartItem.builder().cart(cart).product(p).uom(u).quantity(new BigDecimal(quantity)).build();
    }

    private CartItemResponse responseWithSubtotal() {
        CartItemResponse response = mock(CartItemResponse.class);
        when(response.subtotal()).thenReturn(BigDecimal.ZERO);
        return response;
    }

    private CartItem pricedItem() {
        return pricedItem("50000", "0", "1", ProductStatus.ACTIVE, "100");
    }

    // UTCID01
    @Test
    void addItem_newItem_shouldCreateItemWithRequestedQuantity() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, new BigDecimal("2"));

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.of(unit));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(true);
        when(unit.getUnitId()).thenReturn(unitId);
        stubAvailability("10");
        when(cartItemRepository.findExisting(cartId, productId, unitId)).thenReturn(Optional.empty());
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        CartResponse response = cartService.addItem(userId, request);
        ArgumentCaptor<CartItem> captor = ArgumentCaptor.forClass(CartItem.class);
        verify(cartItemRepository).save(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualByComparingTo("2");
        assertThat(response).isNotNull();
    }

    // UTCID02
    @Test
    void addItem_existingItem_shouldIncreaseQuantity() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, new BigDecimal("3"));
        CartItem existing = CartItem.builder().quantity(new BigDecimal("2")).build();

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.of(unit));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(true);
        when(unit.getUnitId()).thenReturn(unitId);
        stubAvailability("25");
        when(cartItemRepository.findExisting(cartId, productId, unitId)).thenReturn(Optional.of(existing));
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        cartService.addItem(userId, request);

        assertThat(existing.getQuantity()).isEqualByComparingTo("5");
        verify(cartItemRepository).save(existing);
    }

    // UTCID03
    @Test
    void addItem_noCart_shouldCreateCartFirst() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, BigDecimal.ONE);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenReturn(cart);
        when(cart.getId()).thenReturn(cartId);
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.of(unit));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(true);
        when(unit.getUnitId()).thenReturn(unitId);
        stubAvailability("5");
        when(cartItemRepository.findExisting(cartId, productId, unitId)).thenReturn(Optional.empty());
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        cartService.addItem(userId, request);

        verify(cartRepository).save(any(Cart.class));
        verify(cartItemRepository).save(any(CartItem.class));
    }

    @Test
    void addItem_combinedQuantityAboveStock_shouldLeaveExistingItemUnchanged() {
        CartItem existing = CartItem.builder().quantity(new BigDecimal("2")).build();
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.of(unit));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(true);
        when(unit.getUnitId()).thenReturn(unitId);
        when(cartItemRepository.findExisting(cartId, productId, unitId)).thenReturn(Optional.of(existing));
        stubAvailability("10");

        assertThatThrownBy(() -> cartService.addItem(userId, new AddCartItemRequest(productId, unitId, BigDecimal.ONE)))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(CartErrorCode.CART_INSUFFICIENT_STOCK);
        assertThat(existing.getQuantity()).isEqualByComparingTo("2");
        verify(cartItemRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void addItem_productNotFound_shouldThrow() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, BigDecimal.ONE);
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(productRepository.findById(productId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(userId, request))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void addItem_unitNotFound_shouldThrow() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, BigDecimal.ONE);
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(userId, request))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void addItem_unitBelongsToOtherProduct_shouldThrow() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, BigDecimal.ONE);
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.of(unit));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> cartService.addItem(userId, request))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void addItem_unitNotForSale_shouldThrow() {
        AddCartItemRequest request = new AddCartItemRequest(productId, unitId, BigDecimal.ONE);
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productUnitRepository.findById(unitId)).thenReturn(Optional.of(unit));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(false);

        assertThatThrownBy(() -> cartService.addItem(userId, request))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).save(any());
    }

    // View cart

    // UTCID01
    @Test
    void getMyCart_cartWithItems_shouldReturnItemsAndTotal() {
        // Arrange
        CartItem item1 = pricedItem();
        CartItem item2 = pricedItem();
        CartItemResponse response1 = mock(CartItemResponse.class);
        CartItemResponse response2 = mock(CartItemResponse.class);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of(item1, item2));
        when(cartMapper.toItemResponse(eq(item1), any())).thenReturn(response1);
        when(cartMapper.toItemResponse(eq(item2), any())).thenReturn(response2);
        when(response1.subtotal()).thenReturn(new BigDecimal("50000"));
        when(response2.subtotal()).thenReturn(new BigDecimal("100000"));

        // Act
        CartResponse response = cartService.getMyCart(userId);

        // Assert
        assertThat(response.items()).hasSize(2);
        assertThat(response.totalItems()).isEqualTo(2);
        assertThat(response.totalAmount()).isEqualByComparingTo("150000");
    }

    // UTCID02
    @Test
    void getMyCart_emptyCart_shouldReturnEmptyResponse() {
        // Arrange
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        // Act
        CartResponse response = cartService.getMyCart(userId);

        assertThat(response.items()).isEmpty();
        assertThat(response.totalItems()).isZero();
        assertThat(response.totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // UTCID03
    void getMyCart_noCart_shouldCreateNewCart() {
        // Arrange
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenReturn(cart);
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        // Act
        CartResponse response = cartService.getMyCart(userId);

        // Assert
        verify(cartRepository).save(any(Cart.class));
        assertThat(response.items()).isEmpty();
        assertThat(response.totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // UTCID04
    @Test
    void getMyCart_singleItem_shouldReturnOneItem() {
        // Arrange
        CartItem item = pricedItem();
        CartItemResponse itemResponse = mock(CartItemResponse.class);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of(item));
        when(cartMapper.toItemResponse(eq(item), any())).thenReturn(itemResponse);
        when(itemResponse.subtotal()).thenReturn(new BigDecimal("75000"));

        // Act
        CartResponse response = cartService.getMyCart(userId);

        // Assert
        assertThat(response.totalItems()).isEqualTo(1);
        assertThat(response.totalAmount()).isEqualByComparingTo("75000");
    }

    // Update cart quantity

    // UTCID01
    @Test
    void updateQuantity_validItem_shouldUpdateQuantity() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        UpdateCartItemQuantityRequest request = new UpdateCartItemQuantityRequest(new BigDecimal("5"));
        CartItem item = CartItem.builder()
                .cart(cart)
                .product(product)
                .uom(unit)
                .quantity(new BigDecimal("2"))
                .build();

        when(cartItemRepository.findByIdAndCartUserId(itemId, userId)).thenReturn(Optional.of(item));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(true);
        stubAvailability("25");
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        // Act
        CartResponse response = cartService.updateQuantity(userId, itemId, request);

        // Assert
        assertThat(item.getQuantity()).isEqualByComparingTo("5");
        verify(cartItemRepository).save(item);
        assertThat(response).isNotNull();
    }

    // UTCID02
    @Test
    void updateQuantity_decreaseQuantity_shouldUpdateToNewValue() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        UpdateCartItemQuantityRequest request = new UpdateCartItemQuantityRequest(BigDecimal.ONE);
        CartItem item = CartItem.builder()
                .cart(cart)
                .product(product)
                .uom(unit)
                .quantity(new BigDecimal("4"))
                .build();

        when(cartItemRepository.findByIdAndCartUserId(itemId, userId)).thenReturn(Optional.of(item));
        when(product.getProductId()).thenReturn(productId);
        when(unit.getProductId()).thenReturn(productId);
        when(unit.isSale()).thenReturn(true);
        stubAvailability("5");
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        // Act
        cartService.updateQuantity(userId, itemId, request);

        // Assert
        assertThat(item.getQuantity()).isEqualByComparingTo("1");
        verify(cartItemRepository).save(item);
    }

    // UTCID03
    @Test
    void updateQuantity_itemNotFound_shouldThrow() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        UpdateCartItemQuantityRequest request = new UpdateCartItemQuantityRequest(new BigDecimal("5"));

        when(cartItemRepository.findByIdAndCartUserId(itemId, userId)).thenReturn(Optional.empty());

        // Act - Assert
        assertThatThrownBy(() -> cartService.updateQuantity(userId, itemId, request))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void updateQuantity_itemBelongsToOtherUser_shouldThrow() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UpdateCartItemQuantityRequest request = new UpdateCartItemQuantityRequest(new BigDecimal("5"));

        when(cartItemRepository.findByIdAndCartUserId(itemId, otherUserId)).thenReturn(Optional.empty());

        // Act - Assert
        assertThatThrownBy(() -> cartService.updateQuantity(otherUserId, itemId, request))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).save(any());
    }

    // Remove item
    // UTCID01
    @Test
    void removeItem_validItemWithRemainingItems_shouldDeleteAndReturnRemaining() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        CartItem item = CartItem.builder()
                .cart(cart)
                .quantity(new BigDecimal("2"))
                .build();
        CartItem remainingItem = pricedItem();
        CartItemResponse remainingResponse = mock(CartItemResponse.class);

        when(cartItemRepository.findByIdAndCartUserId(itemId, userId)).thenReturn(Optional.of(item));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of(remainingItem));
        when(cartMapper.toItemResponse(eq(remainingItem), any())).thenReturn(remainingResponse);
        when(remainingResponse.subtotal()).thenReturn(new BigDecimal("30000"));

        // Action
        CartResponse response = cartService.removeItem(userId, itemId);

        // Assert
        verify(cartItemRepository).delete(item);
        assertThat(response).isNotNull();
        assertThat(response.items()).hasSize(1);
        assertThat(response.totalAmount()).isEqualByComparingTo("30000");
    }

    // UTCID02
    @Test
    void removeItem_lastItemInCart_shouldReturnEmptyCart() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        CartItem item = CartItem.builder()
                .cart(cart)
                .quantity(new BigDecimal("1"))
                .build();

        when(cartItemRepository.findByIdAndCartUserId(itemId, userId)).thenReturn(Optional.of(item));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        // Action
        CartResponse response = cartService.removeItem(userId, itemId);

        // Assert
        verify(cartItemRepository).delete(item);
        assertThat(response.items()).isEmpty();
        assertThat(response.totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    // UTCID03
    @Test
    void removeItem_itemNotFound_shouldThrow() {
        // Arrange
        UUID itemId = UUID.randomUUID();

        when(cartItemRepository.findByIdAndCartUserId(itemId, userId)).thenReturn(Optional.empty());

        // Action - Assert
        assertThatThrownBy(() -> cartService.removeItem(userId, itemId))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).delete(any());
    }

    // UTCID04
    @Test
    void removeItem_itemBelongsToOtherUser_shouldThrow() {
        // Arrange
        UUID itemId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        when(cartItemRepository.findByIdAndCartUserId(itemId, otherUserId)).thenReturn(Optional.empty());

        // Action - Assert
        assertThatThrownBy(() -> cartService.removeItem(otherUserId, itemId))
                .isInstanceOf(AppException.class);
        verify(cartItemRepository, never()).delete(any());
    }

    // Giá trong giỏ phải khớp giá lúc tạo đơn
    @Test
    void getMyCart_discountedProduct_shouldUseDiscountedPrice() {
        CartItem item = pricedItem("33333", "15", "2", ProductStatus.ACTIVE, "100");
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of(item));
        CartItemResponse itemResponse = responseWithSubtotal();
        ArgumentCaptor<CartMapper.ItemState> state = ArgumentCaptor.forClass(CartMapper.ItemState.class);
        when(cartMapper.toItemResponse(eq(item), state.capture())).thenReturn(itemResponse);

        cartService.getMyCart(userId);

        // 33333 * 85 / 100 = 28333.05 -> 28333 (HALF_UP, như OrderServiceImpl)
        assertThat(state.getValue().originalUnitPrice()).isEqualByComparingTo("33333");
        assertThat(state.getValue().discountPercent()).isEqualByComparingTo("15");
        assertThat(state.getValue().unitPrice()).isEqualByComparingTo("28333");
        assertThat(state.getValue().subtotal()).isEqualByComparingTo("56666");
        assertThat(state.getValue().availableQuantity()).isEqualByComparingTo("100");
        assertThat(state.getValue().purchasable()).isTrue();
    }

    @Test
    void getMyCart_discontinuedProduct_shouldNotBePurchasable() {
        CartItem item = pricedItem("50000", "0", "1", ProductStatus.DISCONTINUE, "0");
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of(item));
        CartItemResponse itemResponse = responseWithSubtotal();
        ArgumentCaptor<CartMapper.ItemState> state = ArgumentCaptor.forClass(CartMapper.ItemState.class);
        when(cartMapper.toItemResponse(eq(item), state.capture())).thenReturn(itemResponse);

        cartService.getMyCart(userId);

        assertThat(state.getValue().purchasable()).isFalse();
    }

    @Test
    void getMyCart_quantityAboveStock_shouldNotBePurchasable() {
        CartItem item = pricedItem("50000", "0", "5", ProductStatus.ACTIVE, "3");
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of(item));
        CartItemResponse itemResponse = responseWithSubtotal();
        ArgumentCaptor<CartMapper.ItemState> state = ArgumentCaptor.forClass(CartMapper.ItemState.class);
        when(cartMapper.toItemResponse(eq(item), state.capture())).thenReturn(itemResponse);

        cartService.getMyCart(userId);

        assertThat(state.getValue().availableQuantity()).isEqualByComparingTo("3");
        assertThat(state.getValue().purchasable()).isFalse();
    }

    // Xóa nhiều item
    @Test
    void removeItems_withIds_shouldDeleteOnlyThoseInUsersCart() {
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        CartResponse response = cartService.removeItems(userId, new RemoveCartItemsRequest(ids));

        verify(cartItemRepository).deleteByCartIdAndIdIn(cartId, ids);
        verify(cartItemRepository, never()).deleteAllByCartId(any());
        assertThat(response.items()).isEmpty();
    }

    @Test
    void removeItems_noBody_shouldClearCart() {
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cart.getId()).thenReturn(cartId);
        when(cartItemRepository.findAllByCartId(cartId)).thenReturn(List.of());

        cartService.removeItems(userId, null);
        cartService.removeItems(userId, new RemoveCartItemsRequest(List.of()));

        verify(cartItemRepository, times(2)).deleteAllByCartId(cartId);
        verify(cartItemRepository, never()).deleteByCartIdAndIdIn(any(), any());
    }

}
