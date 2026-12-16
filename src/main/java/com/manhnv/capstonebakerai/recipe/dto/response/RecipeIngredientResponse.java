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
public class RecipeIngredientResponse {
    private UUID id;
    private UUID recipeId;
    private UUID ingredientId;
    private String ingredientName;
    private CatalogStatus ingredientStatus;
    private String note;
    private BigDecimal quantity;
    private UUID unitId;
    private String unitName;
}
