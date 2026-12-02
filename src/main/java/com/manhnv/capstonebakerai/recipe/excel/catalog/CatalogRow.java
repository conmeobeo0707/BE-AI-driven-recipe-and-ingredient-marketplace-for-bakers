package com.manhnv.capstonebakerai.recipe.excel.catalog;

import java.util.List;

public record CatalogRow(int rowNumber, String name, List<String> aliases) {
}
