package com.manhnv.capstonebakerai.recipe.excel.dto;

import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnit;

import java.math.BigDecimal;

public record ParsedStepIngredient(int rowNumber, Ingredient ingredient, BigDecimal quantity, MeasurementUnit unit,
                                   String note) {
}
