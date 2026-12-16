package com.manhnv.capstonebakerai.recipe.dto.response;

import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeStepToolResponse {
    private UUID id;
    private UUID recipeStepId;
    private UUID recipeToolId;
    private UUID toolId;
    private String toolName;
    private CatalogStatus toolStatus;
    private BigDecimal quantity;
    private String note;
}
