package com.manhnv.capstonebakerai.recipe.unit.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MeasurementUnitResponse {
    private UUID id;
    private String name;
    private CatalogStatus status;
    private Long usageCount;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<MeasurementUnitAliasResponse> aliases;
}
