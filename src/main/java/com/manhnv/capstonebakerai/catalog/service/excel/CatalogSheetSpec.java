package com.manhnv.capstonebakerai.catalog.service.excel;

public record CatalogSheetSpec(String itemLabel, String fileName, boolean withAliases, boolean withStatus,
                               int maxNameLength) {
}
