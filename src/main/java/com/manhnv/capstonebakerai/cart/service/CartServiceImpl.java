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
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.product.repository.ProductUnitRepository;
import com.manhnv.capstonebakerai.product.service.ProductPricing;
import com.manhnv.capstonebakerai.product.service.ProductService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CartServiceImpl implements CartService{

    CartRepository cartRepository;
    CartItemRepository cartItemRepository;
    ProductRepository productRepository;
    ProductUnitRepository productUnitRepository;
    CartMapper cartMapper;
    ProductService productService;

    @Override
    @Transactional
    public CartResponse getMyCart(UUID userId) {
        return buildResponse(getOrCreateCart(userId));
    }

    @Override
    @Transactional
    public CartResponse addItem(UUID userId, AddCartItemRequest request) {
        Cart cart = getOrCreateCart(userId);

        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new AppException(CartErrorCode.CART_PRODUCT_NOT_FOUND));

        requireSaleProduct(product);

        ProductUnit unit = productUnitRepository.findById(request.uomId())
                .orElseThrow(() -> new AppException(CartErrorCode.CART_UNIT_NOT_FOUND));
        BigDecimal conversionFactor = requireSaleUnit(product, unit);

        CartItem item = cartItemRepository
                .findExisting(cart.getId(), product.getProductId(), unit.getUnitId())
                .orElse(null);

        BigDecimal quantity = item == null ? request.quantity() : item.getQuantity().add(request.quantity());
        requireAvailableQuantity(product, conversionFactor, quantity);
        if (item != null) {
            item.setQuantity(quantity);
        } else {
            item = CartItem.builder()
                    .cart(cart)
                    .product(product)
                    .uom(unit)
                    .quantity(quantity)
                    .build();
        }
        cartItemRepository.save(item);

        return buildResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse updateQuantity(UUID userId, UUID itemId, UpdateCartItemQuantityRequest request) {
        CartItem item = findItemOrThrow(userId, itemId);
        Product product = item.getProduct();
        requireSaleProduct(product);
        BigDecimal conversionFactor = requireSaleUnit(product, item.getUom());
        requireAvailableQuantity(product, conversionFactor, request.quantity());
        item.setQuantity(request.quantity());
        cartItemRepository.save(item);
        return buildResponse(item.getCart());
    }

    @Override
    @Transactional
    public CartResponse removeItem(UUID userId, UUID itemId) {
        CartItem item = findItemOrThrow(userId, itemId);
        Cart cart = item.getCart();
        cartItemRepository.delete(item);
        return buildResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse removeItems(UUID userId, RemoveCartItemsRequest request) {
        Cart cart = getOrCreateCart(userId);
        List<UUID> itemIds = request == null ? null : request.itemIds();
        if (itemIds == null || itemIds.isEmpty()) {
            cartItemRepository.deleteAllByCartId(cart.getId());
        } else {
            // chỉ xóa item thuộc giỏ của user; id lạ/đã xóa bị bỏ qua để client gọi lại an toàn
            cartItemRepository.deleteByCartIdAndIdIn(cart.getId(), itemIds);
        }
        return buildResponse(cart);
    }

    private Cart getOrCreateCart(UUID userId) {
        return cartRepository.findByUserId(userId)
                .orElseGet(() -> cartRepository.save(Cart.builder()
                        .userId(userId)
                        .build())
                );
    }

    private CartItem findItemOrThrow(UUID userId, UUID itemId) {
        return cartItemRepository.findByIdAndCartUserId(itemId, userId)
                .orElseThrow(() -> new AppException(CartErrorCode.CART_ITEM_NOT_FOUND));
    }

    private void requireSaleProduct(Product product) {
        if (product.getStatus() == ProductStatus.DISCONTINUE) {
            throw new AppException(CartErrorCode.CART_PRODUCT_NOT_FOUND);
        }
    }

    private BigDecimal requireSaleUnit(Product product, ProductUnit unit) {
        if (!isSaleUnit(product, unit)) {
            throw new AppException(CartErrorCode.CART_UNIT_NOT_AVAILABLE);
        }
        return unit.getConversionFactor();
    }

    private boolean isSaleUnit(Product product, ProductUnit unit) {
        BigDecimal factor = unit.getConversionFactor();
        return product.getProductId().equals(unit.getProductId()) && unit.isSale()
                && unit.getStatus() == UnitStatus.ACTIVE && unit.getWeightGram() != null && unit.getWeightGram() > 0
                && factor != null && factor.signum() > 0;
    }

    private void requireAvailableQuantity(Product product, BigDecimal conversionFactor, BigDecimal quantity) {
        ProductResponse availability = productService.get(product.getProductId());
        BigDecimal required = quantity.max(BigDecimal.ONE).multiply(conversionFactor);
        if (availability.saleableQuantity().compareTo(required) < 0) {
            throw new AppException(CartErrorCode.CART_INSUFFICIENT_STOCK);
        }
    }

    private CartResponse buildResponse(Cart cart) {
        Map<UUID, ProductResponse> availability = new HashMap<>();
        Map<UUID, BigDecimal> expiryRemaining = new HashMap<>();
        List<CartItemResponse> items = cartItemRepository.findAllByCartId(cart.getId()).stream()
                .map(item -> cartMapper.toItemResponse(item, itemState(item, availability, expiryRemaining)))
                .toList();

        BigDecimal totalAmount = items.stream()
                .map(CartItemResponse::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CartResponse(cart.getId(), items, items.size(), totalAmount);
    }

    private CartMapper.ItemState itemState(CartItem item, Map<UUID, ProductResponse> availability,
            Map<UUID, BigDecimal> expiryRemaining) {
        Product product = item.getProduct();
        ProductUnit unit = item.getUom();

        BigDecimal originalPrice = unit.getSellingPrice();
        BigDecimal discountPercent = product.getDiscountPercent() != null ? product.getDiscountPercent() : BigDecimal.ZERO;
        BigDecimal unitPrice = originalPrice == null
                ? BigDecimal.ZERO
                : ProductPricing.discountedUnitPrice(originalPrice, discountPercent);

        ProductResponse stock = availability.computeIfAbsent(product.getProductId(), productService::get);
        BigDecimal availableQuantity = stock.units() == null ? BigDecimal.ZERO : stock.units().stream()
                .filter(u -> u.unitId().equals(unit.getUnitId()))
                .map(ProductUnitResponse::availableQuantity)
                .findFirst()
                .orElse(BigDecimal.ZERO);

        // cùng điều kiện với lúc tạo đơn (OrderServiceImpl.resolveLines) và kiểm tra tồn kho của giỏ
        boolean purchasable = originalPrice != null
                && product.getStatus() == ProductStatus.ACTIVE
                && isSaleUnit(product, unit)
                && stock.saleableQuantity() != null
                && stock.saleableQuantity().compareTo(
                        item.getQuantity().max(BigDecimal.ONE).multiply(unit.getConversionFactor())) >= 0;

        BigDecimal expiryPrice = purchasable ? ProductPricing.expiryDiscountUnitPrice(product, unit) : null;
        BigDecimal expiryQuantity = BigDecimal.ZERO;
        if (expiryPrice != null && stock.expiryDiscountQuantity() != null) {
            expiryRemaining.putIfAbsent(product.getProductId(), stock.expiryDiscountQuantity());
            expiryQuantity = ProductPricing.takeDiscountedQuantity(expiryRemaining, product.getProductId(),
                    unit.getConversionFactor(), item.getQuantity());
        }
        return new CartMapper.ItemState(originalPrice, discountPercent, unitPrice,
                ProductPricing.lineTotal(unitPrice, expiryPrice, item.getQuantity(), expiryQuantity),
                availableQuantity, purchasable, expiryQuantity, expiryQuantity.signum() > 0 ? expiryPrice : null);
    }
}
