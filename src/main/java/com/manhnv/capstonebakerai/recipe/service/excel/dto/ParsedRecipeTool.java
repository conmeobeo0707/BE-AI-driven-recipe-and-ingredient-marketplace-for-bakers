package com.manhnv.capstonebakerai.recipe.service.excel.dto;

import com.manhnv.capstonebakerai.catalog.entity.Tool;

import java.math.BigDecimal;

public record ParsedRecipeTool(Tool tool, BigDecimal quantity) {
}
