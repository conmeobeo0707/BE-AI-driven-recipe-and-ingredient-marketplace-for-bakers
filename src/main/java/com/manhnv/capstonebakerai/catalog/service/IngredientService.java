package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface IngredientService {
    IngredientResponse getById(UUID id);
    IngredientResponse create(IngredientRequest request);
    IngredientResponse update(UUID id, IngredientRequest request);
    IngredientResponse approve(UUID id, ApproveCatalogItemRequest request);
    void delete(UUID id);

    // One filter at a time, in this order: missingAllergenInfo (no allergen tagged at all), allergenId,
    // vegetarianStatus; search narrows each of them by name.
    PageResponse<IngredientResponse> getAll(CatalogStatus status, String search, UUID allergenId,
                                            boolean missingAllergenInfo, VegetarianStatus vegetarianStatus,
                                            Pageable pageable);

    default PageResponse<IngredientResponse> getAll(CatalogStatus status, String search, UUID allergenId,
                                                    boolean missingAllergenInfo, Pageable pageable) {
        return getAll(status, search, allergenId, missingAllergenInfo, null, pageable);
    }
}
