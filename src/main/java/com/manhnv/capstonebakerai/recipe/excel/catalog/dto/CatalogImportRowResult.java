package com.manhnv.capstonebakerai.recipe.excel.catalog.dto;

import com.manhnv.capstonebakerai.recipe.excel.catalog.CatalogImportAction;

import java.util.List;

public record CatalogImportRowResult(int rowNumber, String name, CatalogImportAction action, List<String> aliasesAdded) {
}
