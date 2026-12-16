package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergen;
import com.manhnv.capstonebakerai.allergen.exception.AllergenErrorCode;
import com.manhnv.capstonebakerai.allergen.repository.IngredientAllergenRepository;
import com.manhnv.capstonebakerai.common.exception.AppException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for IngredientAllergenServiceImpl.
 * UTCID numbers match sheets "GetIngredientAllergens", "GetAllergensByIngredients" and "ReplaceIngredientAllergens"
 * in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class IngredientAllergenServiceImplTest {

    @Mock IngredientAllergenRepository repository;
    @Mock AllergenService allergenService;

    @InjectMocks IngredientAllergenServiceImpl service;

    private final UUID flour = UUID.randomUUID();
    private final UUID butter = UUID.randomUUID();
    private final AllergenResponse gluten = allergen("Gluten", true);
    private final AllergenResponse milk = allergen("Sữa", true);
    private final AllergenResponse egg = allergen("Trứng", true);

    private static AllergenResponse allergen(String name, boolean active) {
        return new AllergenResponse(UUID.randomUUID(), name, null, active);
    }

    private void givenLinks(UUID ingredientId, AllergenResponse... allergens) {
        when(repository.findAllByIngredientId(ingredientId)).thenReturn(java.util.Arrays.stream(allergens)
                .map(allergen -> new IngredientAllergen(ingredientId, allergen.id())).toList());
    }

    @SuppressWarnings("unchecked")
    private List<IngredientAllergen> savedLinks() {
        ArgumentCaptor<List<IngredientAllergen>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(captor.capture());
        return captor.getValue();
    }

    // ================= getByIngredientId =================
    @Nested
    class GetByIngredientId {

        // UTCID01
        @Test
        void getByIngredientId_taggedIngredient_shouldReturnItsAllergens() {
            givenLinks(butter, milk);
            when(allergenService.getByIds(Set.of(milk.id()))).thenReturn(List.of(milk));

            assertThat(service.getByIngredientId(butter)).containsExactly(milk);
        }

        // UTCID02
        @Test
        void getByIngredientId_untaggedIngredient_shouldReturnEmpty() {
            givenLinks(butter);
            when(allergenService.getByIds(Set.of())).thenReturn(List.of());

            assertThat(service.getByIngredientId(butter)).isEmpty();
        }
    }

    // ================= getByIngredientIds =================
    @Nested
    class GetByIngredientIds {

        // UTCID01
        @Test
        void getByIngredientIds_twoIngredients_shouldGroupAndSortByName() {
            when(repository.findAllByIngredientIdIn(List.of(flour, butter))).thenReturn(List.of(
                    new IngredientAllergen(butter, milk.id()),
                    new IngredientAllergen(flour, gluten.id()),
                    new IngredientAllergen(butter, egg.id())));
            when(allergenService.getByIds(Set.of(milk.id(), gluten.id(), egg.id()))).thenReturn(List.of(gluten, milk, egg));

            Map<UUID, List<AllergenResponse>> result = service.getByIngredientIds(List.of(flour, butter));

            assertThat(result.get(flour)).containsExactly(gluten);
            assertThat(result.get(butter)).containsExactly(milk, egg);
        }

        // UTCID02
        @Test
        void getByIngredientIds_noLinks_shouldReturnEmptyMapWithoutLoadingAllergens() {
            when(repository.findAllByIngredientIdIn(List.of(flour))).thenReturn(List.of());

            assertThat(service.getByIngredientIds(List.of(flour))).isEmpty();
            verifyNoInteractions(allergenService);
        }

        // UTCID03
        @Test
        void getByIngredientIds_emptyInput_shouldNotQuery() {
            assertThat(service.getByIngredientIds(List.of())).isEmpty();
            verifyNoInteractions(repository, allergenService);
        }

        // UTCID04
        @Test
        void getByIngredientIds_allergenStartingWithD_shouldComeBeforeG() {
            AllergenResponse soy = allergen("Đậu nành", true);
            when(repository.findAllByIngredientIdIn(List.of(butter))).thenReturn(List.of(
                    new IngredientAllergen(butter, egg.id()),
                    new IngredientAllergen(butter, soy.id()),
                    new IngredientAllergen(butter, milk.id()),
                    new IngredientAllergen(butter, gluten.id())));
            when(allergenService.getByIds(Set.of(egg.id(), soy.id(), milk.id(), gluten.id())))
                    .thenReturn(List.of(gluten, milk, egg, soy));

            assertThat(service.getByIngredientIds(List.of(butter)).get(butter))
                    .containsExactly(soy, gluten, milk, egg);
        }
    }

    // ================= replace =================
    @Nested
    class Replace {

        // UTCID01
        @Test
        void replace_activeAllergens_shouldDeleteOldLinksThenSaveNewOnes() {
            givenLinks(butter, egg);
            when(allergenService.getActiveByIds(Set.of(milk.id()))).thenReturn(List.of(milk));

            service.replace(butter, Set.of(egg.id(), milk.id()));

            InOrder order = inOrder(repository);
            order.verify(repository).deleteAllByIngredientId(butter);
            order.verify(repository).saveAll(anyList());
            assertThat(savedLinks())
                    .allSatisfy(link -> assertThat(link.getIngredientId()).isEqualTo(butter))
                    .extracting(IngredientAllergen::getAllergenId).containsExactlyInAnyOrder(egg.id(), milk.id());
        }

        // UTCID02
        @Test
        void replace_emptySet_shouldRemoveAllLinks() {
            givenLinks(butter, milk);
            when(allergenService.getActiveByIds(Set.of())).thenReturn(List.of());

            service.replace(butter, Set.of());

            verify(repository).deleteAllByIngredientId(butter);
            assertThat(savedLinks()).isEmpty();
        }

        // UTCID03
        @Test
        void replace_keepAllergenThatWasTurnedOff_shouldBeAllowed() {
            givenLinks(flour, gluten);
            when(allergenService.getActiveByIds(Set.of())).thenReturn(List.of());

            service.replace(flour, Set.of(gluten.id()));

            assertThat(savedLinks()).extracting(IngredientAllergen::getAllergenId).containsExactly(gluten.id());
        }

        // UTCID04
        @Test
        void replace_addInactiveOrUnknownAllergen_shouldRejectAndKeepLinks() {
            givenLinks(flour, gluten);
            UUID unknown = UUID.randomUUID();
            when(allergenService.getActiveByIds(Set.of(unknown))).thenReturn(List.of());

            assertThatThrownBy(() -> service.replace(flour, Set.of(gluten.id(), unknown)))
                    .isInstanceOf(AppException.class)
                    .extracting(exception -> ((AppException) exception).getErrorCode())
                    .isEqualTo(AllergenErrorCode.INVALID_ALLERGEN_SELECTION);
            verify(repository, never()).deleteAllByIngredientId(any());
            verify(repository, never()).saveAll(anyList());
        }
    }

    // ================= removeAll =================
    @Nested
    class RemoveAll {

        // UTCID01
        @Test
        void removeAll_shouldDeleteEveryLinkOfTheIngredient() {
            service.removeAll(flour);

            verify(repository).deleteAllByIngredientId(flour);
        }
    }
}
