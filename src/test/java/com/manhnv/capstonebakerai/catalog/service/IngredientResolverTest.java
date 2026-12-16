package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for IngredientResolver.resolveExact (map a name returned by the vision model to a shared ingredient).
 * UTCID numbers match sheet "ResolveIngredientName" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class IngredientResolverTest {

    @Mock IngredientAliasRepository aliasRepository;
    @Mock IngredientRepository ingredientRepository;
    @Spy IngredientNormalizer normalizer = new IngredientNormalizer();

    @InjectMocks IngredientResolver resolver;

    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Ingredient sugar = Ingredient.builder().id(UUID.randomUUID()).name("Đường").build();

    private IngredientAlias alias(Ingredient ingredient, String name) {
        IngredientAlias alias = new IngredientAlias();
        alias.setIngredient(ingredient);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalizer.canonical(name));
        return alias;
    }

    // UTCID01
    @Test
    void resolveExact_englishAlias_shouldReturnIngredientWithoutScanningSharedIngredients() {
        IngredientAlias flourAlias = alias(flour, "Flour");
        when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.of(flourAlias));

        assertThat(resolver.resolveExact("Flour")).contains(flour);
        verifyNoInteractions(ingredientRepository);
    }

    // UTCID02
    @Test
    void resolveExact_sharedIngredientNameWithoutDiacritics_shouldNotMatch() {
        when(aliasRepository.findByNormalizedAlias("bot mi")).thenReturn(Optional.empty());
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(sugar, flour));

        assertThat(resolver.resolveExact("bot mi")).isEmpty();
    }

    // UTCID03
    @Test
    void resolveExact_uppercaseVietnameseName_shouldMatchByName() {
        when(aliasRepository.findByNormalizedAlias("đường")).thenReturn(Optional.empty());
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(flour, sugar));

        assertThat(resolver.resolveExact("ĐƯỜNG")).contains(sugar);
    }

    // UTCID04
    @Test
    void resolveExact_unknownName_shouldReturnEmpty() {
        when(aliasRepository.findByNormalizedAlias("chocolate")).thenReturn(Optional.empty());
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(flour, sugar));

        assertThat(resolver.resolveExact("Chocolate")).isEmpty();
    }

    // UTCID05
    @Test
    void resolveExact_blankName_shouldReturnEmptyWithoutQuerying() {
        assertThat(resolver.resolveExact("   ")).isEmpty();
        assertThat(resolver.resolveExact(null)).isEmpty();
        verify(aliasRepository, never()).findByNormalizedAlias(anyString());
        verifyNoInteractions(ingredientRepository);
    }

    // UTCID06
    @Test
    void resolveExact_vietnameseAliasWithDiacritics_shouldMatchByAlias() {
        IngredientAlias vietnameseAlias = alias(flour, "Bột mì đa dụng");
        when(aliasRepository.findByNormalizedAlias("bột mì đa dụng")).thenReturn(Optional.of(vietnameseAlias));

        assertThat(resolver.resolveExact("Bột Mì Đa Dụng")).contains(flour);
        verifyNoInteractions(ingredientRepository);
    }
}
