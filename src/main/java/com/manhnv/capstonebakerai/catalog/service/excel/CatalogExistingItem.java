package com.manhnv.capstonebakerai.catalog.service.excel;

import java.util.List;

public record CatalogExistingItem<T>(T entity, String name, boolean published, List<String> aliases) {
}
