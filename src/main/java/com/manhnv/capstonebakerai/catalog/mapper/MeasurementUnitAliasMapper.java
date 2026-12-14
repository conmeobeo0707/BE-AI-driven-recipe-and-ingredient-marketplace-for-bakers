package com.manhnv.capstonebakerai.catalog.mapper;

import com.manhnv.capstonebakerai.catalog.dto.request.SaveMeasurementUnitAliasRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitAliasResponse;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnitAlias;

public class MeasurementUnitAliasMapper {

    public static MeasurementUnitAliasResponse toDTO(MeasurementUnitAlias entity) {
        if (entity == null) return null;
        return new MeasurementUnitAliasResponse(entity.getId(), entity.getUnit().getId(), entity.getAlias(),
                entity.getNormalizedAlias(), entity.getCreatedAt());
    }

    // Copies the alias as typed; the service then stores the tidied name and its normalized form.
    public static MeasurementUnitAlias toEntity(SaveMeasurementUnitAliasRequest request, MeasurementUnit unit) {
        if (request == null) return null;
        MeasurementUnitAlias entity = new MeasurementUnitAlias();
        entity.setUnit(unit);
        entity.setAlias(request.alias());
        return entity;
    }
}
