package com.manhnv.capstonebakerai.recipe.excel.catalog;

import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.excel.catalog.dto.CatalogImportResultResponse;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnitAlias;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MeasurementUnitExcelService {

    public static final CatalogSheetSpec SPEC = new CatalogSheetSpec(
            "đơn vị", "unit_import_template.xlsx", true, true, 50);

    private final MeasurementUnitRepository repository;
    private final MeasurementUnitAliasRepository aliasRepository;
    private final IngredientNormalizer normalizer;
    private final CatalogImportPlanner planner;

    @Transactional(readOnly = true)
    public byte[] buildTemplate() {
        return CatalogExcelSupport.buildTemplate(SPEC, existing());
    }

    @Transactional
    public CatalogImportResultResponse importFile(MultipartFile file, boolean dryRun) {
        List<CatalogRow> rows = CatalogExcelSupport.readRows(file, SPEC);
        aliasRepository.lockNameRegistry();
        List<CatalogPlannedRow<MeasurementUnit>> plan = planner.plan(SPEC, rows, existing());
        if (!dryRun) {
            try {
                plan.forEach(this::apply);
                aliasRepository.flush();
            } catch (DataIntegrityViolationException exception) {
                throw CatalogExcelSupport.saveFailed();
            }
        }
        return CatalogImportResultResponse.of(dryRun, plan);
    }

    private void apply(CatalogPlannedRow<MeasurementUnit> row) {
        MeasurementUnit unit = row.existing() == null
                ? MeasurementUnit.builder().name(row.name()).build()
                : row.existing();
        if (row.action() != CatalogImportAction.SKIPPED) {
            unit.setStatus(CatalogStatus.PUBLISHED);
            unit = repository.saveAndFlush(unit);
        }
        List<MeasurementUnitAlias> aliases = new ArrayList<>();
        for (String name : row.newAliases()) {
            MeasurementUnitAlias alias = new MeasurementUnitAlias();
            alias.setUnit(unit);
            alias.setAlias(name);
            alias.setNormalizedAlias(normalizer.normalize(name));
            aliases.add(alias);
        }
        aliasRepository.saveAll(aliases);
    }

    private List<CatalogExistingItem<MeasurementUnit>> existing() {
        Map<UUID, List<String>> aliases = aliasRepository.findAll().stream()
                .collect(Collectors.groupingBy(alias -> alias.getUnit().getId(),
                        Collectors.mapping(MeasurementUnitAlias::getAlias, Collectors.toList())));
        return repository.findAllByOrderByNameAscIdAsc().stream()
                .map(unit -> new CatalogExistingItem<>(unit, unit.getName(),
                        unit.getStatus() == CatalogStatus.PUBLISHED,
                        aliases.getOrDefault(unit.getId(), List.of())))
                .toList();
    }
}
