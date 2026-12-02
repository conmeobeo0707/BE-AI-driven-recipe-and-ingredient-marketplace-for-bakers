package com.manhnv.capstonebakerai.recipe.ingredientalias.service;

import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.ingredientalias.entity.IngredientAlias;
import com.manhnv.capstonebakerai.recipe.ingredientalias.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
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

    // UTCID01
    @Test
    void resolveExact_englishAlias_shouldReturnIngredientWithoutScanningSharedIngredients() {
        IngredientAlias alias = new IngredientAlias();
        alias.setIngredient(flour);
        alias.setAlias("Flour");
        alias.setNormalizedAlias("flour");
        when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.of(alias));

        assertThat(resolver.resolveExact("Flour")).contains(flour);
        verifyNoInteractions(ingredientRepository);
    }

    // UTCID02
    @Test
    void resolveExact_sharedIngredientNameWithoutDiacritics_shouldMatchByName() {
        when(aliasRepository.findByNormalizedAlias("bot mi")).thenReturn(Optional.empty());
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(sugar, flour));

        assertThat(resolver.resolveExact("bot mi")).contains(flour);
    }

    // UTCID03
    @Test
    void resolveExact_uppercaseVietnameseName_shouldMatchByName() {
        when(aliasRepository.findByNormalizedAlias("duong")).thenReturn(Optional.empty());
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
}
