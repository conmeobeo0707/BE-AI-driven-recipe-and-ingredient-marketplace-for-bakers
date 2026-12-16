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
public class RecipeStepIngredientResponse {
    private UUID id;
    private UUID recipeStepId;
    private UUID recipeIngredientId;
    private UUID ingredientId;
    private String ingredientName;
    private CatalogStatus ingredientStatus;
    private BigDecimal quantity;
    private UUID unitId;
    private String unitName;
    private String note;
}
