package com.manhnv.capstonebakerai.catalog.config;

import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnitAlias;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * normalized_alias từng lưu khoá bỏ dấu; nay so tên có dấu ({@link IngredientNormalizer#canonical}).
 * Mỗi lần khởi động, tính lại khoá cho alias nào còn khác khoá có dấu. Chạy lại không đổi gì.
 * Khoá có dấu phân biệt chi tiết hơn khoá bỏ dấu, nên không thể đụng ràng buộc unique.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogAliasKeyInitializer implements ApplicationRunner {

    private final IngredientAliasRepository ingredientAliasRepository;
    private final MeasurementUnitAliasRepository unitAliasRepository;
    private final IngredientNormalizer normalizer;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<IngredientAlias> ingredientAliases = new ArrayList<>();
        for (IngredientAlias alias : ingredientAliasRepository.findAll()) {
            String key = normalizer.canonical(alias.getAlias());
            if (!key.isEmpty() && !key.equals(alias.getNormalizedAlias())) {
                alias.setNormalizedAlias(key);
                ingredientAliases.add(alias);
            }
        }
        ingredientAliasRepository.saveAll(ingredientAliases);

        List<MeasurementUnitAlias> unitAliases = new ArrayList<>();
        for (MeasurementUnitAlias alias : unitAliasRepository.findAll()) {
            String key = normalizer.canonical(alias.getAlias());
            if (!key.isEmpty() && !key.equals(alias.getNormalizedAlias())) {
                alias.setNormalizedAlias(key);
                unitAliases.add(alias);
            }
        }
        unitAliasRepository.saveAll(unitAliases);

        if (!ingredientAliases.isEmpty() || !unitAliases.isEmpty()) {
            log.info("Recomputed accent-sensitive alias keys: {} ingredient aliases, {} unit aliases",
                    ingredientAliases.size(), unitAliases.size());
        }
    }
}
