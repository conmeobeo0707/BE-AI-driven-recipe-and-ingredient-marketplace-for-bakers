package com.manhnv.capstonebakerai.catalog.service.excel;

import java.util.List;

public record CatalogRow(int rowNumber, String name, List<String> aliases) {
}
