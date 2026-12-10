package com.manhnv.capstonebakerai.catalog.service.excel.dto;

import com.manhnv.capstonebakerai.catalog.service.excel.CatalogImportAction;

import java.util.List;

public record CatalogImportRowResult(int rowNumber, String name, CatalogImportAction action, List<String> aliasesAdded) {
}
