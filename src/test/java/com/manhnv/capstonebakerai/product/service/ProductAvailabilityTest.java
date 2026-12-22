package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.product.entities.ChildProduct;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.exception.ProductErrorCode;
import com.manhnv.capstonebakerai.product.repository.*;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ProductAvailabilityTest {
    @Test
    void replacingComboComponentsCalculatesWeightsAndKeepsCustomPrices() {
        var products = mock(ProductRepository.class);
        var units = mock(ProductUnitRepository.class);
        var components = mock(ChildProductRepository.class);
        var service = new ProductServiceImpl(products, units, components,
                mock(UnitPriceHistoryRepository.class), mock(ProductCategoryRepository.class),
                mock(StockLotRepository.class), mock(MediaRepository.class), mock(R2StorageService.class));
        Product combo = product(true, BigDecimal.ZERO);
        Product ingredient = product(false, BigDecimal.ZERO);
        var base = new ProductUnit();
        base.setBase(true);
        base.setConversionFactor(BigDecimal.ONE);
        base.setSellingPrice(new BigDecimal("12345"));
        var box = new ProductUnit();
        box.setConversionFactor(new BigDecimal("3"));
        box.setSellingPrice(new BigDecimal("30000"));
        var ingredientBase = new ProductUnit();
        ingredientBase.setWeightGram(251);
        when(products.lockProducts(Stream.of(combo.getProductId(), ingredient.getProductId()).sorted().toList()))
                .thenReturn(List.of(combo, ingredient));
        when(products.lockProducts(List.of(combo.getProductId()))).thenReturn(List.of(combo));
        when(products.findById(combo.getProductId())).thenReturn(Optional.of(combo));
        when(products.findById(ingredient.getProductId())).thenReturn(Optional.of(ingredient));
        when(units.findByProductIdAndBaseTrueAndStatus(ingredient.getProductId(),
                com.manhnv.capstonebakerai.product.entities.UnitStatus.ACTIVE)).thenReturn(Optional.of(ingredientBase));
        when(units.findByProductId(combo.getProductId())).thenReturn(List.of(base, box));
        var part = part(ingredient);
        part.setQuantity(new BigDecimal("2.5"));
        when(components.findByParentProductId(combo.getProductId())).thenReturn(List.of(part));

        service.setComboItems(combo.getProductId(), List.of(
                new com.manhnv.capstonebakerai.product.dtos.ComboItemRequest(
                        ingredient.getProductId(), new BigDecimal("2.5"))));

        assertEquals(628, base.getWeightGram());
        assertEquals(1884, box.getWeightGram());
        assertEquals(new BigDecimal("12345"), base.getSellingPrice());
        assertEquals(new BigDecimal("30000"), box.getSellingPrice());
    }

    @Test
    void statusRequiresEnoughStockForOneEnabledSaleUnit() {
        var products = mock(ProductRepository.class);
        var units = mock(ProductUnitRepository.class);
        var lots = mock(StockLotRepository.class);
        var service = new ProductServiceImpl(products, units, mock(ChildProductRepository.class),
                mock(UnitPriceHistoryRepository.class), mock(ProductCategoryRepository.class), lots,
                mock(MediaRepository.class), mock(R2StorageService.class));
        UUID productId = UUID.randomUUID();
        var product = new Product();
        product.setProductId(productId);
        product.setStatus(ProductStatus.INACTIVE);
        var bag = new ProductUnit();
        bag.setConversionFactor(new BigDecimal("5"));
        bag.setWeightGram(5000);
        var smallPack = new ProductUnit();
        smallPack.setConversionFactor(BigDecimal.ONE);
        smallPack.setWeightGram(1000);
        smallPack.setSale(false);

        when(products.findById(productId)).thenReturn(Optional.of(product));
        when(products.lockProducts(List.of(productId))).thenReturn(List.of(product));
        when(units.findByProductId(productId)).thenReturn(List.of(bag, smallPack));
        when(lots.sumSaleableQuantity(eq(productId), any(), any())).thenReturn(new BigDecimal("2"));

        var unavailable = service.get(productId);
        assertEquals(ProductStatus.INACTIVE, unavailable.status());
        assertEquals(BigDecimal.ZERO, unavailable.units().getFirst().availableQuantity());

        smallPack.setSale(true);
        assertEquals(ProductStatus.INACTIVE, service.get(productId).status());
        service.refreshStatuses(List.of(productId));
        var available = service.get(productId);
        assertEquals(ProductStatus.ACTIVE, available.status());
        assertEquals(BigDecimal.ZERO, available.units().getFirst().availableQuantity());
        assertEquals(new BigDecimal("2"), available.units().get(1).availableQuantity());
        assertEquals(ProductStatus.ACTIVE, product.getStatus());

        when(lots.sumSaleableQuantity(eq(productId), any(), any())).thenReturn(BigDecimal.ZERO);
        service.refreshStatuses(List.of(productId));
        assertEquals(ProductStatus.INACTIVE, product.getStatus());

        when(lots.sumSaleableQuantity(eq(productId), any(), any())).thenReturn(new BigDecimal("12"));
        service.refreshStatuses(List.of(productId));
        var replenished = service.get(productId);
        assertEquals(ProductStatus.ACTIVE, replenished.status());
        assertEquals(new BigDecimal("2"), replenished.units().getFirst().availableQuantity());
        assertEquals(new BigDecimal("12"), replenished.units().get(1).availableQuantity());

        product.setStatus(ProductStatus.DISCONTINUE);
        service.refreshStatuses(List.of(productId));
        var discontinued = service.get(productId);
        assertEquals(ProductStatus.DISCONTINUE, discontinued.status());
        assertEquals(BigDecimal.ZERO, discontinued.units().get(1).availableQuantity());
    }

    @Test
    void nestedComboSharesOneStockBalanceAcrossBranches() {
        var products = mock(ProductRepository.class);
        var units = mock(ProductUnitRepository.class);
        var components = mock(ChildProductRepository.class);
        var lots = mock(StockLotRepository.class);
        var service = new ProductServiceImpl(products, units, components,
                mock(UnitPriceHistoryRepository.class), mock(ProductCategoryRepository.class), lots,
                mock(MediaRepository.class), mock(R2StorageService.class));

        Product bundle = product(true, BigDecimal.ZERO);
        Product first = product(true, BigDecimal.ZERO);
        Product second = product(true, BigDecimal.ZERO);
        Product butter = product(false, BigDecimal.ONE);
        for (Product item : List.of(bundle, first, second, butter)) {
            when(products.findById(item.getProductId())).thenReturn(Optional.of(item));
        }
        when(components.findByParentProductId(bundle.getProductId())).thenReturn(List.of(part(first), part(second)));
        when(components.findByParentProductId(first.getProductId())).thenReturn(List.of(part(butter)));
        when(components.findByParentProductId(second.getProductId())).thenReturn(List.of(part(butter)));
        when(components.findParentProductIds(List.of(butter.getProductId())))
                .thenReturn(List.of(first.getProductId(), second.getProductId()));
        when(components.findParentProductIds(List.of(first.getProductId(), second.getProductId())))
                .thenReturn(List.of(bundle.getProductId()));
        when(products.lockProducts(Stream.of(bundle, first, second, butter).map(Product::getProductId).sorted().toList()))
                .thenReturn(List.of(bundle, first, second, butter));

        var unit = new ProductUnit();
        unit.setConversionFactor(BigDecimal.ONE);
        unit.setWeightGram(100);
        when(units.findByProductId(bundle.getProductId())).thenReturn(List.of(unit));

        when(lots.sumSaleableQuantity(eq(butter.getProductId()), any(), any())).thenReturn(BigDecimal.ONE);
        service.refreshStatuses(List.of(butter.getProductId()));
        assertEquals(Map.of(butter.getProductId(), new BigDecimal("2")), service.getSaleRequirements(bundle.getProductId()));
        var outOfStock = service.get(bundle.getProductId());
        assertEquals(ProductStatus.INACTIVE, outOfStock.status());
        assertEquals(BigDecimal.ZERO, outOfStock.saleableQuantity());
        assertEquals(BigDecimal.ZERO, service.calculateComboStock(bundle.getProductId()));

        var page = PageRequest.of(0, 10);
        when(products.findAll(org.mockito.ArgumentMatchers.<Specification<Product>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(bundle)));
        assertEquals(bundle.getStatus(),
                service.list(null, null, null, null, ProductStatus.INACTIVE, page).getContent().getFirst().status());

        butter.setStockQuantity(new BigDecimal("2"));
        when(lots.sumSaleableQuantity(eq(butter.getProductId()), any(), any())).thenReturn(new BigDecimal("2"));
        service.refreshStatuses(List.of(butter.getProductId()));
        var inStock = service.get(bundle.getProductId());
        assertEquals(ProductStatus.ACTIVE, inStock.status());
        assertEquals(0, BigDecimal.ONE.compareTo(inStock.saleableQuantity()));

        second.setName("Second combo");
        second.setStatus(ProductStatus.DISCONTINUE);
        service.refreshStatuses(List.of(butter.getProductId()));
        assertEquals(ProductStatus.DISCONTINUE, second.getStatus());
        assertEquals(ProductStatus.INACTIVE, bundle.getStatus());
        assertEquals(BigDecimal.ZERO, service.calculateComboStock(bundle.getProductId()));
        var discontinued = assertThrows(AppException.class, () -> service.getSaleRequirements(bundle.getProductId()));
        assertEquals(ProductErrorCode.PRODUCT_DISCONTINUED, discontinued.getErrorCode());
        assertEquals(Map.of("productId", second.getProductId(), "productName", "Second combo"), discontinued.getData());

        second.setStatus(ProductStatus.ACTIVE);
        when(components.findByParentProductId(second.getProductId())).thenReturn(List.of());
        service.refreshStatuses(List.of(butter.getProductId()));
        assertEquals(ProductStatus.INACTIVE, bundle.getStatus());
        assertEquals(BigDecimal.ZERO, service.calculateComboStock(bundle.getProductId()));
        var incomplete = assertThrows(AppException.class, () -> service.getSaleRequirements(bundle.getProductId()));
        assertEquals(ProductErrorCode.COMBO_REQUIREMENTS_INCOMPLETE, incomplete.getErrorCode());
        assertEquals(Map.of("productId", second.getProductId(), "productName", "Second combo"), incomplete.getData());
    }

    private Product product(boolean combo, BigDecimal stock) {
        var product = new Product();
        product.setProductId(UUID.randomUUID());
        product.setCombo(combo);
        product.setStockQuantity(stock);
        return product;
    }

    private ChildProduct part(Product product) {
        var part = new ChildProduct();
        part.setChildrenProductId(product.getProductId());
        part.setQuantity(BigDecimal.ONE);
        return part;
    }
}
