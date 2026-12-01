package com.manhnv.capstonebakerai.recipe.ingredientalias.service;

import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.ingredientalias.dto.IngredientCandidate;
import com.manhnv.capstonebakerai.recipe.ingredientalias.dto.IngredientCandidate.MatchType;
import com.manhnv.capstonebakerai.recipe.ingredientalias.entity.IngredientAlias;
import com.manhnv.capstonebakerai.recipe.ingredientalias.exception.IngredientAliasErrorCode;
import com.manhnv.capstonebakerai.recipe.ingredientalias.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for IngredientLookupService (manual ingredient search).
 * Data used by every case: shared ingredients Bột mì, Đường, Bơ, Trứng gà, Muối and
 * aliases Flour / All-purpose flour (Bột mì), Sugar (Đường), Butter (Bơ).
 * UTCID numbers match sheets "SearchIngredients" and "SearchIngredientsBatch" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class IngredientLookupServiceTest {

    @Mock IngredientRepository ingredientRepository;
    @Mock IngredientAliasRepository aliasRepository;
    @Spy IngredientNormalizer normalizer = new IngredientNormalizer();

    @InjectMocks IngredientLookupService lookupService;

    private Ingredient flour;
    private Ingredient sugar;
    private Ingredient butter;
    private Ingredient egg;
    private Ingredient salt;

    @BeforeEach
    void setUp() {
        flour = ingredient("Bột mì");
        sugar = ingredient("Đường");
        butter = ingredient("Bơ");
        egg = ingredient("Trứng gà");
        salt = ingredient("Muối");
    }

    private static Ingredient ingredient(String name) {
        return Ingredient.builder().id(UUID.randomUUID()).name(name).build();
    }

    private static IngredientAlias alias(Ingredient ingredient, String alias) {
        IngredientAlias entity = new IngredientAlias();
        entity.setIngredient(ingredient);
        entity.setAlias(alias);
        entity.setNormalizedAlias(new IngredientNormalizer().normalize(alias));
        return entity;
    }

    private void givenSharedIngredients() {
        List<IngredientAlias> aliases = List.of(
                alias(flour, "Flour"),
                alias(flour, "All-purpose flour"),
                alias(sugar, "Sugar"),
                alias(butter, "Butter"));
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(flour, sugar, butter, egg, salt));
        when(aliasRepository.findAll()).thenReturn(aliases);
    }

    private static void assertInvalidSearch(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(IngredientAliasErrorCode.INVALID_SEARCH);
    }

    // ================= search =================
    @Nested
    class Search {

        // UTCID01
        @Test
        void search_exactVietnameseName_shouldReturnExactMatch() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("Bột mì", 5);

            assertThat(result).singleElement().satisfies(candidate -> {
                assertThat(candidate.ingredientId()).isEqualTo(flour.getId());
                assertThat(candidate.ingredientName()).isEqualTo("Bột mì");
                assertThat(candidate.matchedName()).isEqualTo("Bột mì");
                assertThat(candidate.matchType()).isEqualTo(MatchType.EXACT);
                assertThat(candidate.similarity()).isEqualTo(1.0);
            });
        }

        // UTCID02
        @Test
        void search_uppercaseWithoutDiacritics_shouldStillMatchExactly() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("BOT MI", 5);

            assertThat(result).singleElement().satisfies(candidate -> {
                assertThat(candidate.ingredientId()).isEqualTo(flour.getId());
                assertThat(candidate.matchType()).isEqualTo(MatchType.EXACT);
            });
        }

        // UTCID03
        @Test
        void search_englishAlias_shouldReturnIngredientOnceWithBestMatch() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("flour", 5);

            // "Flour" matches exactly and "All-purpose flour" partially: only the best row per ingredient is kept.
            assertThat(result).singleElement().satisfies(candidate -> {
                assertThat(candidate.ingredientId()).isEqualTo(flour.getId());
                assertThat(candidate.ingredientName()).isEqualTo("Bột mì");
                assertThat(candidate.matchedName()).isEqualTo("Flour");
                assertThat(candidate.matchType()).isEqualTo(MatchType.EXACT);
            });
        }

        // UTCID04
        @Test
        void search_partOfName_shouldReturnPartialMatchWithLengthRatio() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("trung", 5);

            assertThat(result).singleElement().satisfies(candidate -> {
                assertThat(candidate.ingredientId()).isEqualTo(egg.getId());
                assertThat(candidate.matchType()).isEqualTo(MatchType.PARTIAL);
                assertThat(candidate.similarity()).isEqualTo(0.625);
            });
        }

        // UTCID05
        @Test
        void search_typo_shouldReturnFuzzyMatch() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("sugr", 5);

            assertThat(result).singleElement().satisfies(candidate -> {
                assertThat(candidate.ingredientId()).isEqualTo(sugar.getId());
                assertThat(candidate.matchedName()).isEqualTo("Sugar");
                assertThat(candidate.matchType()).isEqualTo(MatchType.FUZZY);
                assertThat(candidate.similarity()).isEqualTo(0.8);
            });
        }

        // UTCID06
        @Test
        void search_similarityExactly075_shouldBeIncluded() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("muoj", 5);

            assertThat(result).singleElement().satisfies(candidate -> {
                assertThat(candidate.ingredientId()).isEqualTo(salt.getId());
                assertThat(candidate.matchType()).isEqualTo(MatchType.FUZZY);
                assertThat(candidate.similarity()).isEqualTo(0.75);
            });
        }

        // UTCID07
        @Test
        void search_similarityBelow075_shouldReturnNothing() {
            givenSharedIngredients();

            assertThat(lookupService.search("fluor", 5)).isEmpty();
        }

        // UTCID08
        @Test
        void search_exactAndPartialMatches_shouldRankExactFirst() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("bo", 5);

            assertThat(result).extracting(IngredientCandidate::ingredientId).containsExactly(butter.getId(), flour.getId());
            assertThat(result).extracting(IngredientCandidate::matchType).containsExactly(MatchType.EXACT, MatchType.PARTIAL);
        }

        // UTCID09
        @Test
        void search_limitOne_shouldKeepOnlyBestCandidate() {
            givenSharedIngredients();

            List<IngredientCandidate> result = lookupService.search("bo", 1);

            assertThat(result).extracting(IngredientCandidate::ingredientId).containsExactly(butter.getId());
        }

        // UTCID10
        @Test
        void search_emptyKeyword_shouldReturnFirstSharedIngredientsUpToLimit() {
            when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(flour, sugar, butter, egg, salt));

            List<IngredientCandidate> result = lookupService.search(null, 3);

            assertThat(result).extracting(IngredientCandidate::ingredientName).containsExactly("Bột mì", "Đường", "Bơ");
            assertThat(result).allSatisfy(candidate -> {
                assertThat(candidate.matchType()).isNull();
                assertThat(candidate.similarity()).isZero();
            });
            verifyNoInteractions(aliasRepository);
        }

        // UTCID11
        @Test
        void search_keywordWithOnlySymbols_shouldThrowInvalidSearch() {
            assertInvalidSearch(() -> lookupService.search("@@@", 5));
            verifyNoInteractions(ingredientRepository, aliasRepository);
        }

        // UTCID12
        @Test
        void search_keywordWith151Characters_shouldThrowInvalidSearch() {
            assertInvalidSearch(() -> lookupService.search("a".repeat(151), 5));
            verifyNoInteractions(ingredientRepository, aliasRepository);
        }

        // UTCID13
        @Test
        void search_limitZero_shouldThrowInvalidSearch() {
            assertInvalidSearch(() -> lookupService.search("bo", 0));
        }

        // UTCID14
        @Test
        void search_limit21_shouldThrowInvalidSearch() {
            assertInvalidSearch(() -> lookupService.search("bo", 21));
        }
    }

    // ================= searchAll =================
    @Nested
    class SearchAll {

        // UTCID01
        @Test
        void searchAll_severalNames_shouldReturnCandidatesPerNameLoadingSharedIngredientsOnce() {
            givenSharedIngredients();

            Map<String, List<IngredientCandidate>> result = lookupService.searchAll(List.of("Flour", "trung"), 3);

            assertThat(result).containsOnlyKeys("Flour", "trung");
            assertThat(result.get("Flour")).extracting(IngredientCandidate::ingredientId).containsExactly(flour.getId());
            assertThat(result.get("trung")).extracting(IngredientCandidate::ingredientId).containsExactly(egg.getId());
            verify(ingredientRepository, times(1)).findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED);
            verify(aliasRepository, times(1)).findAll();
        }

        // UTCID02
        @Test
        void searchAll_emptyNameList_shouldReturnEmptyMapWithoutQuerying() {
            assertThat(lookupService.searchAll(List.of(), 3)).isEmpty();
            verifyNoInteractions(ingredientRepository, aliasRepository);
        }

        // UTCID03
        @Test
        void searchAll_nameWithOnlySymbols_shouldMapToEmptyList() {
            givenSharedIngredients();

            Map<String, List<IngredientCandidate>> result = lookupService.searchAll(List.of("@@@", "Sugar"), 3);

            assertThat(result.get("@@@")).isEmpty();
            assertThat(result.get("Sugar")).extracting(IngredientCandidate::ingredientId).containsExactly(sugar.getId());
        }

        // UTCID04
        @Test
        void searchAll_limit21_shouldThrowInvalidSearch() {
            assertInvalidSearch(() -> lookupService.searchAll(List.of("Sugar"), 21));
            verifyNoInteractions(ingredientRepository, aliasRepository);
        }
    }
}
