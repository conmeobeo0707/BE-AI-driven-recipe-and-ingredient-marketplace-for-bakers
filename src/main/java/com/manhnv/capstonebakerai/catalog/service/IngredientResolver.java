package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

// Turns any name (Vietnamese, English, another spelling) into an ingredient: aliases first, then ingredient names.
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IngredientResolver {

    private final IngredientNormalizer normalizer;
    private final IngredientAliasRepository aliasRepository;
    private final IngredientRepository ingredientRepository;

    public Optional<Ingredient> resolveExact(String rawName) {
        // So có dấu, giống catalog: "bot mi" không khớp thẳng "Bột mì" (gợi ý không dấu nằm ở IngredientLookupService).
        String normalized = normalizer.canonical(rawName);
        if (normalized.isBlank()) {
            return Optional.empty();
        }
        Optional<Ingredient> byAlias = aliasRepository.findByNormalizedAlias(normalized).map(IngredientAlias::getIngredient)
                .filter(ingredient -> ingredient.getStatus() == CatalogStatus.PUBLISHED);
        if (byAlias.isPresent()) {
            return byAlias;
        }
        return ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED).stream()
                .filter(ingredient -> normalized.equals(normalizer.canonical(ingredient.getName())))
                .findFirst();
    }
}
