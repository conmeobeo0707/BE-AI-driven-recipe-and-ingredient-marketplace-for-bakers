package com.manhnv.capstonebakerai.recipe.service.excel.dto;

import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;

import java.math.BigDecimal;

public record ParsedRecipeIngredient(Ingredient ingredient, BigDecimal quantity, MeasurementUnit unit) {
}
