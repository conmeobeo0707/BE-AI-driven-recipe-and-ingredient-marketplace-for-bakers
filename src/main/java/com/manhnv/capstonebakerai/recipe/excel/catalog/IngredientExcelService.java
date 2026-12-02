package com.manhnv.capstonebakerai.recipe.excel.catalog;

import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.excel.catalog.dto.CatalogImportResultResponse;
import com.manhnv.capstonebakerai.recipe.ingredientalias.entity.IngredientAlias;
import com.manhnv.capstonebakerai.recipe.ingredientalias.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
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
public class IngredientExcelService {

    public static final CatalogSheetSpec SPEC = new CatalogSheetSpec(
            "nguyên liệu", "ingredient_import_template.xlsx", true, true, 150);

    private final IngredientRepository repository;
    private final IngredientAliasRepository aliasRepository;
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
        List<CatalogPlannedRow<Ingredient>> plan = planner.plan(SPEC, rows, existing());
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

    private void apply(CatalogPlannedRow<Ingredient> row) {
        Ingredient ingredient = row.existing() == null
                ? Ingredient.builder().name(row.name()).build()
                : row.existing();
        if (row.action() != CatalogImportAction.SKIPPED) {
            ingredient.setStatus(CatalogStatus.PUBLISHED);
            ingredient = repository.saveAndFlush(ingredient);
        }
        List<IngredientAlias> aliases = new ArrayList<>();
        for (String name : row.newAliases()) {
            IngredientAlias alias = new IngredientAlias();
            alias.setIngredient(ingredient);
            alias.setAlias(name);
            alias.setNormalizedAlias(normalizer.normalize(name));
            aliases.add(alias);
        }
        aliasRepository.saveAll(aliases);
    }

    private List<CatalogExistingItem<Ingredient>> existing() {
        Map<UUID, List<String>> aliases = aliasRepository.findAll().stream()
                .collect(Collectors.groupingBy(alias -> alias.getIngredient().getId(),
                        Collectors.mapping(IngredientAlias::getAlias, Collectors.toList())));
        return repository.findAllByOrderByNameAscIdAsc().stream()
                .map(ingredient -> new CatalogExistingItem<>(ingredient, ingredient.getName(),
                        ingredient.getStatus() == CatalogStatus.PUBLISHED,
                        aliases.getOrDefault(ingredient.getId(), List.of())))
                .toList();
    }
}
