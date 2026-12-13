package com.manhnv.capstonebakerai.catalog.mapper;

import com.manhnv.capstonebakerai.catalog.dto.request.MeasurementUnitRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitResponse;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;

public class MeasurementUnitMapper {

    public static MeasurementUnitResponse toDTO(MeasurementUnit entity, long usageCount) {
        if (entity == null) return null;
        return MeasurementUnitResponse.builder()
                .id(entity.getId())
                .name(entity.getName())
                .status(entity.getStatus())
                .usageCount(usageCount)
                .build();
    }

    public static MeasurementUnit toEntity(MeasurementUnitRequest request) {
        if (request == null) return null;
        MeasurementUnit entity = new MeasurementUnit();
        entity.setName(request.getName());
        return entity;
    }
}
