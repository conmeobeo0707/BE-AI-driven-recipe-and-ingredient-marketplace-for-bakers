package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.MeasurementUnitRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitResponse;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface MeasurementUnitService {

    PageResponse<MeasurementUnitResponse> getAll(CatalogStatus requestedStatus, String search, Pageable pageable);

    MeasurementUnitResponse getById(UUID id);

    MeasurementUnitResponse create(MeasurementUnitRequest request);

    MeasurementUnitResponse update(UUID id, MeasurementUnitRequest request);

    MeasurementUnitResponse approve(UUID id, ApproveCatalogItemRequest request);

    void delete(UUID id);
}
