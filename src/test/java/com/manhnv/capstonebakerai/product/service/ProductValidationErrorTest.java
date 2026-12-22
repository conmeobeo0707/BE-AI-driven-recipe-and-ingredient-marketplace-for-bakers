package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.product.dtos.ComboItemRequest;
import com.manhnv.capstonebakerai.product.dtos.ProductUnitRequest;
import com.manhnv.capstonebakerai.product.dtos.ProductUpsertRequest;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.exception.ProductErrorCode;
import com.manhnv.capstonebakerai.product.repository.*;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductValidationErrorTest {
    private final ProductRepository products = mock(ProductRepository.class);
    private final ProductUnitRepository units = mock(ProductUnitRepository.class);
    private final ChildProductRepository components = mock(ChildProductRepository.class);
    private final ProductService service = new ProductServiceImpl(products, units, components,
            mock(UnitPriceHistoryRepository.class), mock(ProductCategoryRepository.class),
            mock(StockLotRepository.class), mock(MediaRepository.class), mock(R2StorageService.class));

    @Test
    void createRejectsDuplicateUnitNamesIgnoringCaseAndWhitespace() {
        stubCreatedProduct();
        var request = request(List.of(unit("Pack", true, 100), unit(" pack ", false, 100)));
        var error = assertThrows(AppException.class, () -> service.create(request));

        assertEquals(ProductErrorCode.PRODUCT_UNIT_NAME_DUPLICATE, error.getErrorCode());
        assertEquals(Map.of("unitName", "pack"), error.getData());
        verify(units, never()).save(any());
    }

    @Test
    void createRejectsMissingOrMultipleActiveBaseUnits() {
        stubCreatedProduct();
        var noBase = request(List.of(unit("Pack", false, 100)));
        var twoBases = request(List.of(unit("Pack", true, 100), unit("Box", true, 200)));
        assertEquals(ProductErrorCode.PRODUCT_BASE_UNIT_INVALID,
                assertThrows(AppException.class, () -> service.create(noBase)).getErrorCode());
        assertEquals(ProductErrorCode.PRODUCT_BASE_UNIT_INVALID,
                assertThrows(AppException.class, () -> service.create(twoBases)).getErrorCode());
        verify(units, never()).save(any());
    }

    @Test
    void createRejectsSaleUnitWithoutWeight() {
        stubCreatedProduct();
        var request = request(List.of(unit("Pack", true, null)));

        var error = assertThrows(AppException.class, () -> service.create(request));

        assertEquals(ProductErrorCode.PRODUCT_UNIT_WEIGHT_REQUIRED, error.getErrorCode());
        assertEquals(Map.of("unitName", "Pack"), error.getData());
        verify(units, never()).save(any());
    }

    @Test
    void getActiveInventoryUnitDistinguishesMissingAndInactiveUnits() {
        var product = new Product();
        var productId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        product.setProductId(productId);
        product.setName("Sugar");
        when(products.findById(productId)).thenReturn(Optional.of(product));

        var missing = assertThrows(AppException.class, () -> service.getActiveInventoryUnit(productId, unitId));
        assertEquals(ProductErrorCode.PRODUCT_UNIT_NOT_FOUND, missing.getErrorCode());

        var unit = new ProductUnit();
        unit.setUnitId(unitId);
        unit.setProductId(productId);
        unit.setStatus(UnitStatus.INACTIVE);
        when(units.findByUnitIdAndProductId(unitId, productId)).thenReturn(Optional.of(unit));

        var inactive = assertThrows(AppException.class, () -> service.getActiveInventoryUnit(productId, unitId));
        assertEquals(ProductErrorCode.PRODUCT_UNIT_INACTIVE, inactive.getErrorCode());
        var data = Map.of("productId", productId, "productName", "Sugar", "unitId", unitId);
        assertEquals(data, missing.getData());
        assertEquals(data, inactive.getData());
        unit.setStatus(UnitStatus.ACTIVE);
        assertEquals(unitId, service.getActiveInventoryUnit(productId, unitId).unitId());
    }

    @Test
    void createRejectsMaxStockBelowMinimum() {
        var request = new ProductUpsertRequest("SKU", "Sugar", null, null, null, null, null,
                BigDecimal.TEN, BigDecimal.ONE, null, null, false, List.of(unit("Pack", true, 100)), null);
        assertEquals(ProductErrorCode.PRODUCT_STOCK_LIMIT_INVALID,
                assertThrows(AppException.class, () -> service.create(request)).getErrorCode());
        verifyNoInteractions(products, units);
    }

    @Test
    void setComboItemsRejectsEmptyListAndSelfReference() {
        var comboId = UUID.randomUUID();
        var combo = new Product();
        combo.setProductId(comboId);
        combo.setCombo(true);
        when(products.lockProducts(List.of(comboId))).thenReturn(List.of(combo));

        assertEquals(ProductErrorCode.COMBO_EMPTY,
                assertThrows(AppException.class, () -> service.setComboItems(comboId, List.of())).getErrorCode());
        assertEquals(ProductErrorCode.COMBO_CYCLE, assertThrows(AppException.class,
                () -> service.setComboItems(comboId, List.of(new ComboItemRequest(comboId, BigDecimal.ONE)))).getErrorCode());
        verify(components, never()).deleteByParentProductId(any());
    }

    @Test
    void listReportsProductSearchLimitAndField() {
        var error = assertThrows(AppException.class, () -> service.list(null, "a".repeat(256),
                null, null, null, PageRequest.of(0, 10)));
        assertEquals(ProductErrorCode.KEYWORD_TOO_LONG, error.getErrorCode());
        assertEquals(Map.of("field", "brand", "maxLength", 255), error.getData());
        verifyNoInteractions(products);
    }

    private void stubCreatedProduct() {
        UUID id = UUID.randomUUID();
        when(products.save(any(Product.class))).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setProductId(id);
            when(products.findById(id)).thenReturn(Optional.of(product));
            return product;
        });
    }

    private ProductUpsertRequest request(List<ProductUnitRequest> productUnits) {
        return new ProductUpsertRequest("SKU", "Sugar", null, null, null, null,
                null, null, null, null, null, false, productUnits, null);
    }

    private ProductUnitRequest unit(String name, boolean base, Integer weight) {
        return new ProductUnitRequest(null, name, BigDecimal.ONE, base, true, BigDecimal.TEN, null, weight);
    }
}
