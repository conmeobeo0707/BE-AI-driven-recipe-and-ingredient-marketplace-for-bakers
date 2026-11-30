package com.manhnv.capstonebakerai.recipe.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.recipe.helper.CatalogStatusGuard;
import com.manhnv.capstonebakerai.recipe.ingredientalias.exception.IngredientAliasErrorCode;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.ToolRepository;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnitAlias;
import com.manhnv.capstonebakerai.recipe.unit.exception.MeasurementUnitErrorCode;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CatalogItemResolver {

    private static final int MAX_UNIT_NAME = 50;

    private final IngredientRepository ingredientRepository;
    private final ToolRepository toolRepository;
    private final MeasurementUnitRepository unitRepository;
    private final MeasurementUnitAliasRepository unitAliasRepository;
    private final IngredientNormalizer normalizer;

    public Map<String, MeasurementUnit> unitIndex(boolean publishedOnly) {
        List<MeasurementUnit> units = publishedOnly
                ? unitRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)
                : unitRepository.findAllByOrderByNameAscIdAsc();
        Map<String, MeasurementUnit> index = new HashMap<>();
        for (MeasurementUnit unit : units) {
            putIfNotBlank(index, normalizer.normalize(unit.getName()), unit);
        }
        for (MeasurementUnitAlias alias : unitAliasRepository.findAll()) {
            if (!publishedOnly || alias.getUnit().getStatus() == CatalogStatus.PUBLISHED) {
                putIfNotBlank(index, alias.getNormalizedAlias(), alias.getUnit());
            }
        }
        return index;
    }

    public Optional<MeasurementUnit> resolveUnit(String rawName, Map<String, MeasurementUnit> index) {
        if (rawName == null || rawName.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(index.get(normalizer.normalize(rawName)));
    }

    public Ingredient requirePublishedIngredient(UUID id) {
        Ingredient ingredient = ingredientRepository.findById(id)
                .orElseThrow(() -> new AppException(IngredientAliasErrorCode.INGREDIENT_NOT_FOUND));
        CatalogStatusGuard.requirePublished(ingredient.getStatus(), ingredient.getName());
        return ingredient;
    }

    public Tool requirePublishedTool(UUID id) {
        Tool tool = toolRepository.findById(id)
                .orElseThrow(() -> new AppException(RecipeCatalogErrorCode.TOOL_NOT_FOUND));
        CatalogStatusGuard.requirePublished(tool.getStatus(), tool.getName());
        return tool;
    }

    public MeasurementUnit publishedUnitOrNull(UUID id) {
        if (id == null) {
            return null;
        }
        MeasurementUnit unit = unitRepository.findById(id)
                .orElseThrow(() -> new AppException(MeasurementUnitErrorCode.UNIT_NOT_FOUND));
        CatalogStatusGuard.requirePublished(unit.getStatus(), unit.getName());
        return unit;
    }

    public Ingredient findOrCreateAiIngredient(String name) {
        String trimmed = requireName(name);
        ingredientRepository.insertAiGeneratedIfAbsent(trimmed);
        return ingredientRepository.findByNormalizedName(trimmed).orElseThrow(() -> notCreated(trimmed));
    }

    public Tool findOrCreateAiTool(String name) {
        String trimmed = requireName(name);
        toolRepository.insertAiGeneratedIfAbsent(trimmed);
        return toolRepository.findByNormalizedName(trimmed).orElseThrow(() -> notCreated(trimmed));
    }

    public MeasurementUnit findOrCreateAiUnit(String name) {
        String trimmed = requireName(name);
        if (trimmed.length() > MAX_UNIT_NAME) {
            trimmed = trimmed.substring(0, MAX_UNIT_NAME).trim();
        }
        unitRepository.insertAiGeneratedIfAbsent(trimmed);
        String finalName = trimmed;
        return unitRepository.findByNormalizedName(trimmed).orElseThrow(() -> notCreated(finalName));
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new AppException(CommonErrorCode.INVALID_REQUEST, "name is required");
        }
        return name.trim();
    }

    private static AppException notCreated(String name) {
        return new AppException(CommonErrorCode.INVALID_REQUEST, "Could not create catalog item '" + name + "'");
    }

    private static void putIfNotBlank(Map<String, MeasurementUnit> index, String key, MeasurementUnit unit) {
        if (!key.isEmpty()) {
            index.put(key, unit);
        }
    }
}
