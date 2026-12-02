package com.manhnv.capstonebakerai.recipe.service;

import com.manhnv.capstonebakerai.recipe.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.ToolResponse;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface ToolService {
    ToolResponse getById(UUID id);
    ToolResponse create(ToolRequest request);
    ToolResponse update(UUID id, ToolRequest request);
    ToolResponse approve(UUID id, ApproveCatalogItemRequest request);
    void delete(UUID id);

    PageResponse<ToolResponse> getAll(CatalogStatus status, String search, Pageable pageable);
}
