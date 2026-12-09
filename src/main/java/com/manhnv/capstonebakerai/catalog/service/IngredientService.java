package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface IngredientService {
    IngredientResponse getById(UUID id);
    IngredientResponse create(IngredientRequest request);
    IngredientResponse update(UUID id, IngredientRequest request);
    IngredientResponse approve(UUID id, ApproveCatalogItemRequest request);
    void delete(UUID id);

    // missingAllergenInfo wins over allergenId: it lists ingredients with no allergen tagged at all.
    PageResponse<IngredientResponse> getAll(CatalogStatus status, String search, UUID allergenId,
                                            boolean missingAllergenInfo, Pageable pageable);
}
