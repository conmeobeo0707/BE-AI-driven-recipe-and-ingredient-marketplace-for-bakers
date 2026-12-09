package com.manhnv.capstonebakerai.catalog.service.excel;

import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.service.excel.dto.CatalogImportResultResponse;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ToolExcelService {

    public static final CatalogSheetSpec SPEC = new CatalogSheetSpec(
            "dụng cụ", "tool_import_template.xlsx", false, true, 255);

    private final ToolRepository repository;
    private final CatalogImportPlanner planner;

    @Transactional(readOnly = true)
    public byte[] buildTemplate() {
        return CatalogExcelSupport.buildTemplate(SPEC, existing());
    }

    @Transactional
    public CatalogImportResultResponse importFile(MultipartFile file, boolean dryRun) {
        List<CatalogRow> rows = CatalogExcelSupport.readRows(file, SPEC);
        List<CatalogPlannedRow<Tool>> plan = planner.plan(SPEC, rows, existing());
        if (!dryRun) {
            try {
                for (CatalogPlannedRow<Tool> row : plan) {
                    if (row.action() == CatalogImportAction.SKIPPED) {
                        continue;
                    }
                    Tool tool = row.existing() == null ? Tool.builder().name(row.name()).build() : row.existing();
                    tool.setStatus(CatalogStatus.PUBLISHED);
                    repository.saveAndFlush(tool);
                }
            } catch (DataIntegrityViolationException exception) {
                throw CatalogExcelSupport.saveFailed();
            }
        }
        return CatalogImportResultResponse.of(dryRun, plan);
    }

    private List<CatalogExistingItem<Tool>> existing() {
        return repository.findAllByOrderByNameAscIdAsc().stream()
                .map(tool -> new CatalogExistingItem<>(tool, tool.getName(),
                        tool.getStatus() == CatalogStatus.PUBLISHED, List.<String>of()))
                .toList();
    }
}
