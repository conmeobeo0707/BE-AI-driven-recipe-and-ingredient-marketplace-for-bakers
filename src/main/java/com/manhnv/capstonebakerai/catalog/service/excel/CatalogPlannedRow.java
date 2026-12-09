package com.manhnv.capstonebakerai.catalog.service.excel;

import java.util.List;

public record CatalogPlannedRow<T>(int rowNumber, String name, T existing, CatalogImportAction action,
                                   List<String> newAliases) {
}
