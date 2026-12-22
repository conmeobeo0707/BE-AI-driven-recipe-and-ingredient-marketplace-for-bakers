package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.product.dtos.CategoryRequest;
import com.manhnv.capstonebakerai.product.dtos.CategoryResponse;
import com.manhnv.capstonebakerai.product.entities.ProductCategory;
import com.manhnv.capstonebakerai.product.exception.ProductErrorCode;
import com.manhnv.capstonebakerai.product.repository.ProductCategoryRepository;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class CategoryServiceImpl implements CategoryService {
    private final ProductCategoryRepository categories;
    private final ProductRepository products;

    public CategoryServiceImpl(ProductCategoryRepository categories, ProductRepository products) {
        this.categories = categories;
        this.products = products;
    }

    @Override
    public CategoryResponse create(CategoryRequest request) {
        validate(request);
        ProductCategory category = new ProductCategory();
        category.setCategoryName(request.categoryName().trim());
        return response(categories.save(category));
    }

    @Override
    public CategoryResponse update(UUID categoryId, CategoryRequest request) {
        validate(request);
        ProductCategory category = categories.findById(categoryId)
                .orElseThrow(() -> new AppException(ProductErrorCode.PRODUCT_CATEGORY_NOT_FOUND));
        category.setCategoryName(request.categoryName().trim());
        return response(categories.save(category));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categories.findAll().stream().map(this::response).toList();
    }

    @Override
    public void delete(UUID categoryId) {
        ProductCategory category = categories.findById(categoryId)
                .orElseThrow(() -> new AppException(ProductErrorCode.PRODUCT_CATEGORY_NOT_FOUND));
        if (products.existsByCategoryId(categoryId)) {
            throw new AppException(ProductErrorCode.PRODUCT_CATEGORY_IN_USE);
        }
        try {
            categories.delete(category);
            categories.flush();
        } catch (DataIntegrityViolationException exception) {
            // A product may reference the category after the initial check.
            if (exception.getMostSpecificCause() instanceof SQLException sql
                    && "23503".equals(sql.getSQLState())) {
                throw new AppException(ProductErrorCode.PRODUCT_CATEGORY_IN_USE);
            }
            throw exception;
        }
    }

    private void validate(CategoryRequest request) {
        if (request == null || request.categoryName() == null || request.categoryName().isBlank()) {
            throw new AppException(ProductErrorCode.INVALID_REQUEST, "Category name is required");
        }
    }

    private CategoryResponse response(ProductCategory category) {
        return new CategoryResponse(category.getProductCategoryId(), category.getCategoryName(), category.getCreatedAt());
    }
}
