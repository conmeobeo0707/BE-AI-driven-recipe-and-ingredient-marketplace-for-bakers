package com.manhnv.capstonebakerai.catalog.service.excel;

import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.catalog.service.excel.dto.CatalogImportResultResponse;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RecipeCategoryExcelService {

    public static final CatalogSheetSpec SPEC = new CatalogSheetSpec(
            "danh mục", "recipe_category_import_template.xlsx", false, false, 255);

    private final RecipeCategoryRepository repository;
    private final CatalogImportPlanner planner;

    @Transactional(readOnly = true)
    public byte[] buildTemplate() {
        return CatalogExcelSupport.buildTemplate(SPEC, existing());
    }

    @Transactional
    public CatalogImportResultResponse importFile(MultipartFile file, boolean dryRun) {
        List<CatalogRow> rows = CatalogExcelSupport.readRows(file, SPEC);
        List<CatalogPlannedRow<RecipeCategory>> plan = planner.plan(SPEC, rows, existing());
        if (!dryRun) {
            try {
                for (CatalogPlannedRow<RecipeCategory> row : plan) {
                    if (row.action() == CatalogImportAction.CREATED) {
                        repository.saveAndFlush(RecipeCategory.builder().name(row.name()).build());
                    }
                }
            } catch (DataIntegrityViolationException exception) {
                throw CatalogExcelSupport.saveFailed();
            }
        }
        return CatalogImportResultResponse.of(dryRun, plan);
    }

    private List<CatalogExistingItem<RecipeCategory>> existing() {
        return repository.findAllByOrderByNameAscIdAsc().stream()
                .map(category -> new CatalogExistingItem<>(category, category.getName(), true, List.<String>of()))
                .toList();
    }
}
