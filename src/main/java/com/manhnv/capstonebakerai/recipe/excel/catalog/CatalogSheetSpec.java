package com.manhnv.capstonebakerai.recipe.excel.catalog;

public record CatalogSheetSpec(String itemLabel, String fileName, boolean withAliases, boolean withStatus,
                               int maxNameLength) {
}
