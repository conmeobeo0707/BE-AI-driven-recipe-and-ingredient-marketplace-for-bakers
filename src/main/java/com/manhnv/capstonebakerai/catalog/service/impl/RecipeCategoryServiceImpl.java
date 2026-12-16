package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.dto.request.RecipeCategoryRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.RecipeCategoryResponse;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.mapper.RecipeCategoryMapper;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.RecipeCategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecipeCategoryServiceImpl implements RecipeCategoryService {

    private final RecipeCategoryRepository repository;
    private final IngredientNormalizer normalizer;

    @Override
    public RecipeCategoryResponse getById(UUID id) {
        RecipeCategory entity = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeCatalogErrorCode.CATEGORY_NOT_FOUND));
        return RecipeCategoryMapper.toDTO(entity);
    }

    @Override
    public RecipeCategoryResponse create(RecipeCategoryRequest request) {
        String name = validName(request.getName());
        if (repository.existsByNormalizedName(name) || nameUsedByAnotherCategory(name, null)) {
            throw nameTaken(name);
        }
        RecipeCategory entity = RecipeCategoryMapper.toEntity(request);
        entity.setName(name);
        return RecipeCategoryMapper.toDTO(save(entity));
    }

    @Override
    public RecipeCategoryResponse update(UUID id, RecipeCategoryRequest request) {
        RecipeCategory existing = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeCatalogErrorCode.CATEGORY_NOT_FOUND));
        String name = validName(request.getName());
        if (repository.existsByNormalizedNameAndIdNot(name, id) || nameUsedByAnotherCategory(name, id)) {
            throw nameTaken(name);
        }
        existing.setName(name);
        return RecipeCategoryMapper.toDTO(save(existing));
    }

    @Override
    public void delete(UUID id) {
        if (!repository.existsById(id)) {
            throw new AppException(RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
        }
        if (repository.isUsedByRecipes(id)) {
            throw new AppException(RecipeCatalogErrorCode.CATEGORY_IN_USE);
        }
        repository.deleteById(id);
    }

    @Override
    public PageResponse<RecipeCategoryResponse> getAll(String search, Pageable pageable) {
        Pageable validatedPageable = VietnameseOrder.sortNameInVietnamese(pageable);

        Page<RecipeCategory> page = (search != null && !search.isBlank())
                ? repository.findByNameContainingIgnoreCase(search.trim(), validatedPageable)
                : repository.findAll(validatedPageable);

        List<RecipeCategoryResponse> categories = page
                .map(RecipeCategoryMapper::toDTO)
                .toList();

        return PageResponse.<RecipeCategoryResponse>builder()
                .content(categories)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    private RecipeCategory save(RecipeCategory category) {
        try {
            return repository.saveAndFlush(category);
        } catch (DataIntegrityViolationException exception) {
            throw nameTaken(category.getName());
        }
    }

    private String validName(String name) {
        if (name == null || name.isBlank()) {
            throw new AppException(RecipeCatalogErrorCode.NAME_REQUIRED);
        }
        return normalizer.tidy(name);
    }

    private boolean nameUsedByAnotherCategory(String name, UUID id) {
        String normalized = normalizer.canonical(name);
        return repository.findAllByOrderByNameAscIdAsc().stream()
                .anyMatch(other -> !other.getId().equals(id) && normalized.equals(normalizer.canonical(other.getName())));
    }

    private static AppException nameTaken(String name) {
        return new AppException(RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS, "Category '" + name + "' already exists");
    }
}
