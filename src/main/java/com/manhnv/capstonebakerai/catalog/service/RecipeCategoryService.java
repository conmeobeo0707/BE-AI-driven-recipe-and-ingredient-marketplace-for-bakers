package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.RecipeCategoryRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.RecipeCategoryResponse;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface RecipeCategoryService {
    RecipeCategoryResponse getById(UUID id);
    RecipeCategoryResponse create(RecipeCategoryRequest request);
    RecipeCategoryResponse update(UUID id, RecipeCategoryRequest request);
    void delete(UUID id);
    PageResponse<RecipeCategoryResponse> getAll(String search, Pageable pageable);
}