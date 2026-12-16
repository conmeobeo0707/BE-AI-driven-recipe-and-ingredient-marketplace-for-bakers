package com.manhnv.capstonebakerai.catalog.service.excel.dto;

import com.manhnv.capstonebakerai.catalog.service.excel.CatalogImportAction;
import com.manhnv.capstonebakerai.catalog.service.excel.CatalogPlannedRow;

import java.util.List;

public record CatalogImportResultResponse(boolean dryRun, int createdCount, int publishedCount, int skippedCount,
                                          int aliasesAddedCount, List<CatalogImportRowResult> rows) {

    public static CatalogImportResultResponse of(boolean dryRun, List<? extends CatalogPlannedRow<?>> plan) {
        List<CatalogImportRowResult> rows = plan.stream()
                .map(row -> new CatalogImportRowResult(row.rowNumber(), row.name(), row.action(), row.newAliases()))
                .toList();
        return new CatalogImportResultResponse(dryRun,
                count(rows, CatalogImportAction.CREATED),
                count(rows, CatalogImportAction.PUBLISHED),
                count(rows, CatalogImportAction.SKIPPED),
                rows.stream().mapToInt(row -> row.aliasesAdded().size()).sum(),
                rows);
    }

    private static int count(List<CatalogImportRowResult> rows, CatalogImportAction action) {
        return (int) rows.stream().filter(row -> row.action() == action).count();
    }
}
