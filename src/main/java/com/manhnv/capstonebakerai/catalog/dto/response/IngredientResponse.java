package com.manhnv.capstonebakerai.catalog.dto.response;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.util.List;
import java.util.UUID;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IngredientResponse {
    private UUID id;
    private String name;
    private CatalogStatus status;
    private Long usageCount;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<IngredientAliasResponse> aliases;
    private List<AllergenResponse> allergens;
    private VegetarianStatus vegetarianStatus;
}
