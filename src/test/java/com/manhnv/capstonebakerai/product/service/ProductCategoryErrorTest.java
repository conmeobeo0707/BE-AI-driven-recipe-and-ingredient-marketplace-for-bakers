package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.product.entities.ProductCategory;
import com.manhnv.capstonebakerai.product.exception.ProductErrorCode;
import com.manhnv.capstonebakerai.product.repository.ProductCategoryRepository;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductCategoryErrorTest {
    private final ProductCategoryRepository categories = mock(ProductCategoryRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final CategoryService service = new CategoryServiceImpl(categories, products);

    @Test
    void deleteRejectsCategoryReferencedByProduct() {
        UUID categoryId = UUID.randomUUID();
        when(categories.findById(categoryId)).thenReturn(Optional.of(new ProductCategory()));
        when(products.existsByCategoryId(categoryId)).thenReturn(true);

        var error = assertThrows(AppException.class, () -> service.delete(categoryId));

        assertEquals(ProductErrorCode.PRODUCT_CATEGORY_IN_USE, error.getErrorCode());
        verify(categories, never()).delete(any(ProductCategory.class));
        verify(categories, never()).flush();
    }

    @Test
    void deleteMapsForeignKeyViolationAfterConcurrentProductCreation() {
        UUID categoryId = UUID.randomUUID();
        var category = new ProductCategory();
        when(categories.findById(categoryId)).thenReturn(Optional.of(category));
        doThrow(new DataIntegrityViolationException("Foreign key violation",
                new SQLException("Category referenced by a product", "23503"))).when(categories).flush();

        assertEquals(ProductErrorCode.PRODUCT_CATEGORY_IN_USE,
                assertThrows(AppException.class, () -> service.delete(categoryId)).getErrorCode());
        verify(categories).delete(category);
    }

    @Test
    void deleteDoesNotReportUnrelatedDatabaseFailureAsCategoryInUse() {
        UUID categoryId = UUID.randomUUID();
        when(categories.findById(categoryId)).thenReturn(Optional.of(new ProductCategory()));
        var failure = new DataIntegrityViolationException("Not-null violation",
                new SQLException("Null value", "23502"));
        doThrow(failure).when(categories).flush();

        assertSame(failure, assertThrows(DataIntegrityViolationException.class, () -> service.delete(categoryId)));
    }

    @Test
    void deleteReportsMissingCategory() {
        assertEquals(ProductErrorCode.PRODUCT_CATEGORY_NOT_FOUND,
                assertThrows(AppException.class, () -> service.delete(UUID.randomUUID())).getErrorCode());
        verifyNoInteractions(products);
    }
}
