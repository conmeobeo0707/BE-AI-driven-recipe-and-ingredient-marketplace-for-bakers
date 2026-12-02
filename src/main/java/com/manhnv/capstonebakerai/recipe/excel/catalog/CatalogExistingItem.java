package com.manhnv.capstonebakerai.recipe.excel.catalog;

import java.util.List;

public record CatalogExistingItem<T>(T entity, String name, boolean published, List<String> aliases) {
}
