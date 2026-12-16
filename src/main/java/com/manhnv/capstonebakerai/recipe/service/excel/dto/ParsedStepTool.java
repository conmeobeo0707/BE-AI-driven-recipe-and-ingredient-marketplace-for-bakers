package com.manhnv.capstonebakerai.recipe.service.excel.dto;

import com.manhnv.capstonebakerai.catalog.entity.Tool;

import java.math.BigDecimal;

public record ParsedStepTool(int rowNumber, Tool tool, BigDecimal quantity, String note) {
}
