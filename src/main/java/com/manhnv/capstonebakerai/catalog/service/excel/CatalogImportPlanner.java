package com.manhnv.capstonebakerai.catalog.service.excel;

import com.manhnv.capstonebakerai.common.excel.ExcelImportValidationException;
import com.manhnv.capstonebakerai.common.excel.ImportError;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CatalogImportPlanner {

    private final IngredientNormalizer normalizer;

    public <T> List<CatalogPlannedRow<T>> plan(CatalogSheetSpec spec, List<CatalogRow> rows,
                                               List<CatalogExistingItem<T>> existing) {
        Map<String, CatalogExistingItem<T>> byName = new HashMap<>();
        Map<String, CatalogExistingItem<T>> byAlias = new HashMap<>();
        for (CatalogExistingItem<T> item : existing) {
            putIfNotBlank(byName, normalizer.canonical(item.name()), item);
            for (String alias : item.aliases()) {
                putIfNotBlank(byAlias, normalizer.canonical(alias), item);
            }
        }

        Map<String, Integer> fileKeys = new HashMap<>();
        List<ImportError> errors = new ArrayList<>();
        List<CatalogPlannedRow<T>> plan = new ArrayList<>();
        for (CatalogRow row : rows) {
            String name = normalizer.tidy(row.name());
            String key = normalizer.canonical(name);
            if (!validName(name, key, spec)) {
                errors.add(error(row, CatalogExcelSupport.COLUMN_NAME, "Tên '" + name + "' không hợp lệ: phải có chữ hoặc số và tối đa "
                        + spec.maxNameLength() + " ký tự"));
                continue;
            }
            Integer previous = fileKeys.putIfAbsent(key, row.rowNumber());
            if (previous != null) {
                errors.add(error(row, CatalogExcelSupport.COLUMN_NAME, "Tên '" + name + "' bị trùng với dòng " + previous));
                continue;
            }
            CatalogExistingItem<T> owner = byName.get(key);
            if (owner == null && byAlias.containsKey(key)) {
                errors.add(error(row, CatalogExcelSupport.COLUMN_NAME, "Tên '" + name + "' đang là tên gọi khác của "
                        + spec.itemLabel() + " '" + byAlias.get(key).name() + "'"));
                continue;
            }

            List<String> newAliases = new ArrayList<>();
            boolean valid = true;
            for (String rawAlias : row.aliases()) {
                String alias = normalizer.tidy(rawAlias);
                String aliasKey = normalizer.canonical(alias);
                if (!validName(alias, aliasKey, spec)) {
                    errors.add(error(row, CatalogExcelSupport.COLUMN_ALIASES, "Alias '" + alias
                            + "' không hợp lệ: phải có chữ hoặc số và tối đa " + spec.maxNameLength() + " ký tự"));
                    valid = false;
                    continue;
                }
                if (aliasKey.equals(key)) {
                    continue;
                }
                Integer aliasRow = fileKeys.putIfAbsent(aliasKey, row.rowNumber());
                if (aliasRow != null) {
                    errors.add(error(row, CatalogExcelSupport.COLUMN_ALIASES, aliasRow == row.rowNumber()
                            ? "Alias '" + alias + "' bị lặp lại trong cùng dòng"
                            : "Alias '" + alias + "' bị trùng với dòng " + aliasRow));
                    valid = false;
                    continue;
                }
                CatalogExistingItem<T> aliasOwner = byAlias.containsKey(aliasKey) ? byAlias.get(aliasKey) : byName.get(aliasKey);
                if (aliasOwner != null && aliasOwner != owner) {
                    errors.add(error(row, CatalogExcelSupport.COLUMN_ALIASES, "Alias '" + alias + "' đã thuộc về "
                            + spec.itemLabel() + " '" + aliasOwner.name() + "'"));
                    valid = false;
                    continue;
                }
                if (aliasOwner == null) {
                    newAliases.add(alias);
                }
            }
            if (!valid) {
                continue;
            }

            CatalogImportAction action = owner == null ? CatalogImportAction.CREATED
                    : owner.published() ? CatalogImportAction.SKIPPED : CatalogImportAction.PUBLISHED;
            plan.add(new CatalogPlannedRow<>(row.rowNumber(), owner == null ? name : owner.name(),
                    owner == null ? null : owner.entity(), action, List.copyOf(newAliases)));
        }

        if (!errors.isEmpty()) {
            throw new ExcelImportValidationException(errors);
        }
        return plan;
    }

    private static boolean validName(String name, String key, CatalogSheetSpec spec) {
        return !key.isEmpty() && name.length() <= spec.maxNameLength();
    }

    private static ImportError error(CatalogRow row, String column, String message) {
        return new ImportError(CatalogExcelSupport.SHEET_INPUT, row.rowNumber(), column, message);
    }

    private static <T> void putIfNotBlank(Map<String, CatalogExistingItem<T>> map, String key, CatalogExistingItem<T> item) {
        if (!key.isEmpty()) {
            map.putIfAbsent(key, item);
        }
    }
}
