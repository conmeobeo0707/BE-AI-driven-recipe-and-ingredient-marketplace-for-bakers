package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.ToolResponse;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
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
