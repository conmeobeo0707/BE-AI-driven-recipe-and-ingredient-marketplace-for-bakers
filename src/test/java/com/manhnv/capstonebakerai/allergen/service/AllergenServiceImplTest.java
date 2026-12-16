package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.dto.SaveAllergenRequest;
import com.manhnv.capstonebakerai.allergen.entity.Allergen;
import com.manhnv.capstonebakerai.allergen.exception.AllergenErrorCode;
import com.manhnv.capstonebakerai.allergen.repository.AllergenRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for AllergenServiceImpl.
 * UTCID numbers match sheets "GetAllAllergens", "GetActiveAllergens", "GetAllergenById", "GetAllergensByIds",
 * "GetActiveAllergensByIds", "CreateAllergen", "UpdateAllergen" and "SetAllergenActive" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class AllergenServiceImplTest {

    @Mock AllergenRepository allergenRepository;

    @InjectMocks AllergenServiceImpl allergenService;

    private static Allergen allergen(String name, boolean active) {
        Allergen allergen = new Allergen();
        allergen.setId(UUID.randomUUID());
        allergen.setName(name);
        allergen.setDescription(name + " allergy");
        allergen.setActive(active);
        return allergen;
    }

    private static List<String> names(List<AllergenResponse> responses) {
        return responses.stream().map(AllergenResponse::name).toList();
    }

    // ================= getAll =================
    @Nested
    class GetAll {

        // UTCID01
        @Test
        void getAll_activeAndInactiveAllergens_shouldReturnAllSortedIgnoringCase() {
            Allergen sesame = allergen("Sesame", true);
            Allergen egg = allergen("egg", false);
            Allergen gluten = allergen("gluten", true);
            when(allergenRepository.findAllByOrderByNameAsc()).thenReturn(List.of(sesame, egg, gluten));

            List<AllergenResponse> responses = allergenService.getAll();

            assertThat(names(responses)).containsExactly("egg", "gluten", "Sesame");
            assertThat(responses).extracting(AllergenResponse::active).containsExactly(false, true, true);
            assertThat(responses.get(2).id()).isEqualTo(sesame.getId());
            assertThat(responses.get(2).description()).isEqualTo("Sesame allergy");
        }

        // UTCID02
        @Test
        void getAll_noAllergens_shouldReturnEmptyList() {
            when(allergenRepository.findAllByOrderByNameAsc()).thenReturn(List.of());

            assertThat(allergenService.getAll()).isEmpty();
        }

        // UTCID03
        @Test
        void getAll_vietnameseNames_shouldFollowVietnameseAlphabet() {
            // The database (C.UTF-8) returns them in code-point order: Đ and accented capitals after Z.
            when(allergenRepository.findAllByOrderByNameAsc()).thenReturn(List.of(
                    allergen("Cá", true), allergen("Dứa", true), allergen("sữa", true), allergen("Trứng", true),
                    allergen("Óc chó", true), allergen("Đậu nành", true), allergen("Đậu phộng", true),
                    allergen("Ốc", true)));

            assertThat(names(allergenService.getAll()))
                    .containsExactly("Cá", "Dứa", "Đậu nành", "Đậu phộng", "Óc chó", "Ốc", "sữa", "Trứng");
        }
    }

    // ================= getActiveAllergens =================
    @Nested
    class GetActiveAllergens {

        // UTCID01
        @Test
        void getActiveAllergens_shouldQueryActiveOnlyAndSortIgnoringCase() {
            when(allergenRepository.findAllByActiveTrueOrderByNameAsc())
                    .thenReturn(List.of(allergen("Soy", true), allergen("gluten", true)));

            List<AllergenResponse> responses = allergenService.getActiveAllergens();

            assertThat(names(responses)).containsExactly("gluten", "Soy");
            assertThat(responses).allSatisfy(response -> assertThat(response.active()).isTrue());
            verify(allergenRepository, never()).findAllByOrderByNameAsc();
        }

        // UTCID02
        @Test
        void getActiveAllergens_noActiveAllergen_shouldReturnEmptyList() {
            when(allergenRepository.findAllByActiveTrueOrderByNameAsc()).thenReturn(List.of());

            assertThat(allergenService.getActiveAllergens()).isEmpty();
        }
    }

    // ================= getById =================
    @Nested
    class GetById {

        // UTCID01
        @Test
        void getById_inactiveAllergen_shouldStillBeReturned() {
            Allergen gluten = allergen("Gluten", false);
            when(allergenRepository.findById(gluten.getId())).thenReturn(Optional.of(gluten));

            AllergenResponse response = allergenService.getById(gluten.getId());

            assertThat(response.id()).isEqualTo(gluten.getId());
            assertThat(response.name()).isEqualTo("Gluten");
            assertThat(response.description()).isEqualTo("Gluten allergy");
            assertThat(response.active()).isFalse();
        }

        // UTCID02
        @Test
        void getById_unknownId_shouldThrowAllergenNotFound() {
            UUID unknown = UUID.randomUUID();
            when(allergenRepository.findById(unknown)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> allergenService.getById(unknown))
                    .isInstanceOf(AppException.class)
                    .extracting(exception -> ((AppException) exception).getErrorCode())
                    .isEqualTo(AllergenErrorCode.ALLERGEN_NOT_FOUND);
        }
    }

    // ================= getByIds =================
    @Nested
    class GetByIds {

        // UTCID01
        @Test
        void getByIds_someIdsUnknown_shouldReturnOnlyFoundAllergensSorted() {
            Allergen sesame = allergen("Sesame", true);
            Allergen gluten = allergen("Gluten", false);
            Set<UUID> ids = Set.of(sesame.getId(), gluten.getId(), UUID.randomUUID());
            when(allergenRepository.findAllByIdIn(ids)).thenReturn(List.of(sesame, gluten));

            List<AllergenResponse> responses = allergenService.getByIds(ids);

            assertThat(names(responses)).containsExactly("Gluten", "Sesame");
        }

        // UTCID02
        @Test
        void getByIds_emptySet_shouldReturnEmptyWithoutQuerying() {
            assertThat(allergenService.getByIds(Set.of())).isEmpty();
            verifyNoInteractions(allergenRepository);
        }
    }

    // ================= getActiveByIds =================
    @Nested
    class GetActiveByIds {

        // UTCID01
        @Test
        void getActiveByIds_allActive_shouldReturnAll() {
            Allergen sesame = allergen("Sesame", true);
            Allergen gluten = allergen("Gluten", true);
            Set<UUID> ids = Set.of(sesame.getId(), gluten.getId());
            when(allergenRepository.findAllByIdInAndActiveTrue(ids)).thenReturn(List.of(sesame, gluten));

            assertThat(names(allergenService.getActiveByIds(ids))).containsExactly("Gluten", "Sesame");
        }

        // UTCID02
        @Test
        void getActiveByIds_oneInactive_shouldExcludeIt() {
            Allergen sesame = allergen("Sesame", true);
            Allergen oldAllergen = allergen("Old allergen", false);
            Set<UUID> ids = Set.of(sesame.getId(), oldAllergen.getId());
            when(allergenRepository.findAllByIdInAndActiveTrue(ids)).thenReturn(List.of(sesame));

            List<AllergenResponse> responses = allergenService.getActiveByIds(ids);

            assertThat(responses).hasSize(1);
            assertThat(names(responses)).containsExactly("Sesame");
            verify(allergenRepository, never()).findAllByIdIn(ids);
        }

        // UTCID03
        @Test
        void getActiveByIds_emptySet_shouldReturnEmptyWithoutQuerying() {
            assertThat(allergenService.getActiveByIds(Set.of())).isEmpty();
            verifyNoInteractions(allergenRepository);
        }
    }

    // ---------- helpers for write operations ----------

    private void givenSaveReturnsArgument() {
        when(allergenRepository.saveAndFlush(any(Allergen.class))).thenAnswer(invocation -> {
            Allergen allergen = invocation.getArgument(0);
            if (allergen.getId() == null) {
                allergen.setId(UUID.randomUUID());
            }
            return allergen;
        });
    }

    private void givenAllergenFound(Allergen allergen) {
        when(allergenRepository.findById(allergen.getId())).thenReturn(Optional.of(allergen));
    }

    private Allergen savedAllergen() {
        ArgumentCaptor<Allergen> captor = ArgumentCaptor.forClass(Allergen.class);
        verify(allergenRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private static void assertAllergenException(ThrowingCallable call, AllergenErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    // ================= create =================
    @Nested
    class Create {

        // UTCID01
        @Test
        void create_validRequest_shouldTrimAndCreateActiveAllergen() {
            givenSaveReturnsArgument();

            AllergenResponse response = allergenService.create(new SaveAllergenRequest("  Gluten  ", "  Gluten allergy  "));

            verify(allergenRepository).existsByNameIgnoreCase("Gluten");
            Allergen saved = savedAllergen();
            assertThat(saved.getName()).isEqualTo("Gluten");
            assertThat(saved.getDescription()).isEqualTo("Gluten allergy");
            assertThat(saved.isActive()).isTrue();
            assertThat(response.id()).isNotNull();
            assertThat(response.name()).isEqualTo("Gluten");
            assertThat(response.active()).isTrue();
        }

        // UTCID02
        @Test
        void create_blankDescription_shouldStoreNull() {
            givenSaveReturnsArgument();

            AllergenResponse response = allergenService.create(new SaveAllergenRequest("Gluten", "   "));

            assertThat(savedAllergen().getDescription()).isNull();
            assertThat(response.description()).isNull();
        }

        // UTCID03
        @Test
        void create_nullDescription_shouldStoreNull() {
            givenSaveReturnsArgument();

            allergenService.create(new SaveAllergenRequest("Gluten", null));

            assertThat(savedAllergen().getDescription()).isNull();
        }

        // UTCID04
        @Test
        void create_nameWith100Characters_shouldKeepName() {
            givenSaveReturnsArgument();
            String name = "B".repeat(100);

            AllergenResponse response = allergenService.create(new SaveAllergenRequest(name, null));

            assertThat(response.name()).isEqualTo(name);
        }

        // UTCID05
        @Test
        void create_nameAlreadyExistsInOtherCase_shouldThrowNameAlreadyExists() {
            when(allergenRepository.existsByNameIgnoreCase("gluten")).thenReturn(true);

            assertAllergenException(() -> allergenService.create(new SaveAllergenRequest("gluten", null)),
                    AllergenErrorCode.ALLERGEN_NAME_ALREADY_EXISTS);
            verify(allergenRepository, never()).saveAndFlush(any());
        }

        // UTCID06
        @Test
        void create_concurrentDuplicateName_shouldThrowNameAlreadyExists() {
            when(allergenRepository.saveAndFlush(any(Allergen.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_allergens_name"));

            assertAllergenException(() -> allergenService.create(new SaveAllergenRequest("Gluten", null)),
                    AllergenErrorCode.ALLERGEN_NAME_ALREADY_EXISTS);
        }
    }

    // ================= update =================
    @Nested
    class Update {

        // UTCID01
        @Test
        void update_newNameAndDescription_shouldSaveAndKeepActiveFlag() {
            Allergen sesame = allergen("Sesame", false);
            givenAllergenFound(sesame);
            givenSaveReturnsArgument();

            AllergenResponse response = allergenService.update(sesame.getId(), new SaveAllergenRequest("  Sesame seed  ", "Sesame seeds and oil"));

            verify(allergenRepository).existsByNameIgnoreCaseAndIdNot("Sesame seed", sesame.getId());
            assertThat(response.id()).isEqualTo(sesame.getId());
            assertThat(response.name()).isEqualTo("Sesame seed");
            assertThat(response.description()).isEqualTo("Sesame seeds and oil");
            assertThat(response.active()).isFalse();
        }

        // UTCID02
        @Test
        void update_ownNameInOtherCase_shouldBeAllowed() {
            Allergen sesame = allergen("Sesame", true);
            givenAllergenFound(sesame);
            givenSaveReturnsArgument();

            AllergenResponse response = allergenService.update(sesame.getId(), new SaveAllergenRequest("SESAME", "Sesame allergy"));

            assertThat(response.name()).isEqualTo("SESAME");
            verify(allergenRepository, never()).existsByNameIgnoreCase(any());
        }

        // UTCID03
        @Test
        void update_nameOfAnotherAllergen_shouldThrowNameAlreadyExistsAndKeepAllergen() {
            Allergen sesame = allergen("Sesame", true);
            givenAllergenFound(sesame);
            when(allergenRepository.existsByNameIgnoreCaseAndIdNot("Gluten", sesame.getId())).thenReturn(true);

            assertAllergenException(() -> allergenService.update(sesame.getId(), new SaveAllergenRequest("Gluten", null)),
                    AllergenErrorCode.ALLERGEN_NAME_ALREADY_EXISTS);
            assertThat(sesame.getName()).isEqualTo("Sesame");
            assertThat(sesame.getDescription()).isEqualTo("Sesame allergy");
            verify(allergenRepository, never()).saveAndFlush(any());
        }

        // UTCID04
        @Test
        void update_nullDescription_shouldClearDescription() {
            Allergen sesame = allergen("Sesame", true);
            givenAllergenFound(sesame);
            givenSaveReturnsArgument();

            AllergenResponse response = allergenService.update(sesame.getId(), new SaveAllergenRequest("Sesame", null));

            assertThat(response.description()).isNull();
        }

        // UTCID05
        @Test
        void update_unknownId_shouldThrowAllergenNotFound() {
            UUID unknown = UUID.randomUUID();
            when(allergenRepository.findById(unknown)).thenReturn(Optional.empty());

            assertAllergenException(() -> allergenService.update(unknown, new SaveAllergenRequest("Sesame", null)),
                    AllergenErrorCode.ALLERGEN_NOT_FOUND);
            verify(allergenRepository, never()).existsByNameIgnoreCaseAndIdNot(any(), any());
            verify(allergenRepository, never()).saveAndFlush(any());
        }
    }

    // ================= setActive =================
    @Nested
    class SetActive {

        // UTCID01
        @Test
        void setActive_deactivateActiveAllergen_shouldSaveInactiveAndKeepOtherFields() {
            Allergen sesame = allergen("Sesame", true);
            givenAllergenFound(sesame);
            givenSaveReturnsArgument();

            AllergenResponse response = allergenService.setActive(sesame.getId(), false);

            assertThat(response.active()).isFalse();
            assertThat(response.name()).isEqualTo("Sesame");
            assertThat(response.description()).isEqualTo("Sesame allergy");
            verify(allergenRepository).saveAndFlush(sesame);
        }

        // UTCID02
        @Test
        void setActive_activateInactiveAllergen_shouldSaveActive() {
            Allergen sesame = allergen("Sesame", false);
            givenAllergenFound(sesame);
            givenSaveReturnsArgument();

            assertThat(allergenService.setActive(sesame.getId(), true).active()).isTrue();
        }

        // UTCID03
        @Test
        void setActive_unknownId_shouldThrowAllergenNotFound() {
            UUID unknown = UUID.randomUUID();
            when(allergenRepository.findById(unknown)).thenReturn(Optional.empty());

            assertAllergenException(() -> allergenService.setActive(unknown, false), AllergenErrorCode.ALLERGEN_NOT_FOUND);
            verify(allergenRepository, never()).saveAndFlush(any());
        }
    }
}
