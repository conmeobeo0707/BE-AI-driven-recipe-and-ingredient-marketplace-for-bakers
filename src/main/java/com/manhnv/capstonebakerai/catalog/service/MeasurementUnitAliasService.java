package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.dto.request.SaveMeasurementUnitAliasRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitAliasResponse;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;

import java.util.List;
import java.util.UUID;

public interface MeasurementUnitAliasService {

    List<MeasurementUnitAliasResponse> getAliases(UUID unitId);

    MeasurementUnitAliasResponse add(UUID unitId, SaveMeasurementUnitAliasRequest request);

    MeasurementUnitAliasResponse update(UUID unitId, UUID aliasId, SaveMeasurementUnitAliasRequest request);

    void delete(UUID unitId, UUID aliasId);

    void addAll(MeasurementUnit unit, List<SaveMeasurementUnitAliasRequest> requests);

    void ensureUnitNameAvailable(String normalized, UUID unitId);

    String validName(String name);

    void lockNameRegistry();
}
