package com.manhnv.capstonebakerai.hobby.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.hobby.dto.HobbyResponse;
import com.manhnv.capstonebakerai.hobby.dto.SaveHobbyRequest;
import com.manhnv.capstonebakerai.hobby.entity.Hobby;
import com.manhnv.capstonebakerai.hobby.exception.HobbyErrorCode;
import com.manhnv.capstonebakerai.hobby.repository.HobbyRepository;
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
 * Unit test cases for HobbyServiceImpl.
 * UTCID numbers match sheets "GetAllHobbies", "GetActiveHobbies", "GetHobbyById", "GetHobbiesByIds",
 * "GetActiveHobbiesByIds", "CreateHobby", "UpdateHobby" and "SetHobbyActive" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class HobbyServiceImplTest {

    @Mock HobbyRepository hobbyRepository;

    @InjectMocks HobbyServiceImpl hobbyService;

    private static Hobby hobby(String name, boolean active) {
        Hobby hobby = new Hobby();
        hobby.setId(UUID.randomUUID());
        hobby.setName(name);
        hobby.setDescription(name + " lovers");
        hobby.setActive(active);
        return hobby;
    }

    private static List<String> names(List<HobbyResponse> responses) {
        return responses.stream().map(HobbyResponse::name).toList();
    }

    // ================= getAll =================
    @Nested
    class GetAll {

        // UTCID01
        @Test
        void getAll_activeAndInactiveHobbies_shouldReturnAllSortedIgnoringCase() {
            Hobby cake = hobby("Cake", true);
            Hobby apple = hobby("apple", false);
            Hobby bread = hobby("bread", true);
            when(hobbyRepository.findAllByOrderByNameAsc()).thenReturn(List.of(cake, apple, bread));

            List<HobbyResponse> responses = hobbyService.getAll();

            assertThat(names(responses)).containsExactly("apple", "bread", "Cake");
            assertThat(responses).extracting(HobbyResponse::active).containsExactly(false, true, true);
            assertThat(responses.get(2).id()).isEqualTo(cake.getId());
            assertThat(responses.get(2).description()).isEqualTo("Cake lovers");
        }

        // UTCID02
        @Test
        void getAll_noHobbies_shouldReturnEmptyList() {
            when(hobbyRepository.findAllByOrderByNameAsc()).thenReturn(List.of());

            assertThat(hobbyService.getAll()).isEmpty();
        }

        // UTCID03
        @Test
        void getAll_vietnameseNames_shouldFollowVietnameseAlphabet() {
            // The database (C.UTF-8) returns them in code-point order: Ă, Â, Đ after Z, lower case after upper.
            when(hobbyRepository.findAllByOrderByNameAsc()).thenReturn(List.of(
                    hobby("An toàn", true), hobby("Bánh ngọt", true), hobby("Bóng đá", true), hobby("bơi lội", true),
                    hobby("yoga", true), hobby("Âm nhạc", true), hobby("Ăn chay", true), hobby("Đọc sách", true)));

            assertThat(names(hobbyService.getAll())).containsExactly(
                    "An toàn", "Ăn chay", "Âm nhạc", "Bánh ngọt", "Bóng đá", "bơi lội", "Đọc sách", "yoga");
        }
    }

    // ================= getActiveHobbies =================
    @Nested
    class GetActiveHobbies {

        // UTCID01
        @Test
        void getActiveHobbies_shouldQueryActiveOnlyAndSortIgnoringCase() {
            when(hobbyRepository.findAllByActiveTrueOrderByNameAsc())
                    .thenReturn(List.of(hobby("Cookie", true), hobby("bread", true)));

            List<HobbyResponse> responses = hobbyService.getActiveHobbies();

            assertThat(names(responses)).containsExactly("bread", "Cookie");
            assertThat(responses).allSatisfy(response -> assertThat(response.active()).isTrue());
            verify(hobbyRepository, never()).findAllByOrderByNameAsc();
        }

        // UTCID02
        @Test
        void getActiveHobbies_noActiveHobby_shouldReturnEmptyList() {
            when(hobbyRepository.findAllByActiveTrueOrderByNameAsc()).thenReturn(List.of());

            assertThat(hobbyService.getActiveHobbies()).isEmpty();
        }
    }

    // ================= getById =================
    @Nested
    class GetById {

        // UTCID01
        @Test
        void getById_inactiveHobby_shouldStillBeReturned() {
            Hobby bread = hobby("Bread", false);
            when(hobbyRepository.findById(bread.getId())).thenReturn(Optional.of(bread));

            HobbyResponse response = hobbyService.getById(bread.getId());

            assertThat(response.id()).isEqualTo(bread.getId());
            assertThat(response.name()).isEqualTo("Bread");
            assertThat(response.description()).isEqualTo("Bread lovers");
            assertThat(response.active()).isFalse();
        }

        // UTCID02
        @Test
        void getById_unknownId_shouldThrowHobbyNotFound() {
            UUID unknown = UUID.randomUUID();
            when(hobbyRepository.findById(unknown)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> hobbyService.getById(unknown))
                    .isInstanceOf(AppException.class)
                    .extracting(exception -> ((AppException) exception).getErrorCode())
                    .isEqualTo(HobbyErrorCode.HOBBY_NOT_FOUND);
        }
    }

    // ================= getByIds =================
    @Nested
    class GetByIds {

        // UTCID01
        @Test
        void getByIds_someIdsUnknown_shouldReturnOnlyFoundHobbiesSorted() {
            Hobby cake = hobby("Cake", true);
            Hobby bread = hobby("Bread", false);
            Set<UUID> ids = Set.of(cake.getId(), bread.getId(), UUID.randomUUID());
            when(hobbyRepository.findAllByIdIn(ids)).thenReturn(List.of(cake, bread));

            List<HobbyResponse> responses = hobbyService.getByIds(ids);

            assertThat(names(responses)).containsExactly("Bread", "Cake");
        }

        // UTCID02
        @Test
        void getByIds_emptySet_shouldReturnEmptyWithoutQuerying() {
            assertThat(hobbyService.getByIds(Set.of())).isEmpty();
            verifyNoInteractions(hobbyRepository);
        }
    }

    // ================= getActiveByIds =================
    @Nested
    class GetActiveByIds {

        // UTCID01
        @Test
        void getActiveByIds_allActive_shouldReturnAll() {
            Hobby cake = hobby("Cake", true);
            Hobby bread = hobby("Bread", true);
            Set<UUID> ids = Set.of(cake.getId(), bread.getId());
            when(hobbyRepository.findAllByIdInAndActiveTrue(ids)).thenReturn(List.of(cake, bread));

            assertThat(names(hobbyService.getActiveByIds(ids))).containsExactly("Bread", "Cake");
        }

        // UTCID02
        @Test
        void getActiveByIds_oneInactive_shouldExcludeIt() {
            Hobby cake = hobby("Cake", true);
            Hobby oldHobby = hobby("Old hobby", false);
            Set<UUID> ids = Set.of(cake.getId(), oldHobby.getId());
            when(hobbyRepository.findAllByIdInAndActiveTrue(ids)).thenReturn(List.of(cake));

            List<HobbyResponse> responses = hobbyService.getActiveByIds(ids);

            assertThat(responses).hasSize(1);
            assertThat(names(responses)).containsExactly("Cake");
            verify(hobbyRepository, never()).findAllByIdIn(ids);
        }

        // UTCID03
        @Test
        void getActiveByIds_emptySet_shouldReturnEmptyWithoutQuerying() {
            assertThat(hobbyService.getActiveByIds(Set.of())).isEmpty();
            verifyNoInteractions(hobbyRepository);
        }
    }

    // ---------- helpers for write operations ----------

    private void givenSaveReturnsArgument() {
        when(hobbyRepository.saveAndFlush(any(Hobby.class))).thenAnswer(invocation -> {
            Hobby hobby = invocation.getArgument(0);
            if (hobby.getId() == null) {
                hobby.setId(UUID.randomUUID());
            }
            return hobby;
        });
    }

    private void givenHobbyFound(Hobby hobby) {
        when(hobbyRepository.findById(hobby.getId())).thenReturn(Optional.of(hobby));
    }

    private Hobby savedHobby() {
        ArgumentCaptor<Hobby> captor = ArgumentCaptor.forClass(Hobby.class);
        verify(hobbyRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private static void assertHobbyException(ThrowingCallable call, HobbyErrorCode errorCode) {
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
        void create_validRequest_shouldTrimAndCreateActiveHobby() {
            givenSaveReturnsArgument();

            HobbyResponse response = hobbyService.create(new SaveHobbyRequest("  Bread  ", "  Bread lovers  "));

            verify(hobbyRepository).existsByNameIgnoreCase("Bread");
            Hobby saved = savedHobby();
            assertThat(saved.getName()).isEqualTo("Bread");
            assertThat(saved.getDescription()).isEqualTo("Bread lovers");
            assertThat(saved.isActive()).isTrue();
            assertThat(response.id()).isNotNull();
            assertThat(response.name()).isEqualTo("Bread");
            assertThat(response.active()).isTrue();
        }

        // UTCID02
        @Test
        void create_blankDescription_shouldStoreNull() {
            givenSaveReturnsArgument();

            HobbyResponse response = hobbyService.create(new SaveHobbyRequest("Bread", "   "));

            assertThat(savedHobby().getDescription()).isNull();
            assertThat(response.description()).isNull();
        }

        // UTCID03
        @Test
        void create_nullDescription_shouldStoreNull() {
            givenSaveReturnsArgument();

            hobbyService.create(new SaveHobbyRequest("Bread", null));

            assertThat(savedHobby().getDescription()).isNull();
        }

        // UTCID04
        @Test
        void create_nameWith100Characters_shouldKeepName() {
            givenSaveReturnsArgument();
            String name = "B".repeat(100);

            HobbyResponse response = hobbyService.create(new SaveHobbyRequest(name, null));

            assertThat(response.name()).isEqualTo(name);
        }

        // UTCID05
        @Test
        void create_nameAlreadyExistsInOtherCase_shouldThrowNameAlreadyExists() {
            when(hobbyRepository.existsByNameIgnoreCase("bread")).thenReturn(true);

            assertHobbyException(() -> hobbyService.create(new SaveHobbyRequest("bread", null)),
                    HobbyErrorCode.HOBBY_NAME_ALREADY_EXISTS);
            verify(hobbyRepository, never()).saveAndFlush(any());
        }

        // UTCID06
        @Test
        void create_concurrentDuplicateName_shouldThrowNameAlreadyExists() {
            when(hobbyRepository.saveAndFlush(any(Hobby.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_hobbies_name"));

            assertHobbyException(() -> hobbyService.create(new SaveHobbyRequest("Bread", null)),
                    HobbyErrorCode.HOBBY_NAME_ALREADY_EXISTS);
        }
    }

    // ================= update =================
    @Nested
    class Update {

        // UTCID01
        @Test
        void update_newNameAndDescription_shouldSaveAndKeepActiveFlag() {
            Hobby cake = hobby("Cake", false);
            givenHobbyFound(cake);
            givenSaveReturnsArgument();

            HobbyResponse response = hobbyService.update(cake.getId(), new SaveHobbyRequest("  Cupcake  ", "Small cakes"));

            verify(hobbyRepository).existsByNameIgnoreCaseAndIdNot("Cupcake", cake.getId());
            assertThat(response.id()).isEqualTo(cake.getId());
            assertThat(response.name()).isEqualTo("Cupcake");
            assertThat(response.description()).isEqualTo("Small cakes");
            assertThat(response.active()).isFalse();
        }

        // UTCID02
        @Test
        void update_ownNameInOtherCase_shouldBeAllowed() {
            Hobby cake = hobby("Cake", true);
            givenHobbyFound(cake);
            givenSaveReturnsArgument();

            HobbyResponse response = hobbyService.update(cake.getId(), new SaveHobbyRequest("CAKE", "Cake lovers"));

            assertThat(response.name()).isEqualTo("CAKE");
            verify(hobbyRepository, never()).existsByNameIgnoreCase(any());
        }

        // UTCID03
        @Test
        void update_nameOfAnotherHobby_shouldThrowNameAlreadyExistsAndKeepHobby() {
            Hobby cake = hobby("Cake", true);
            givenHobbyFound(cake);
            when(hobbyRepository.existsByNameIgnoreCaseAndIdNot("Bread", cake.getId())).thenReturn(true);

            assertHobbyException(() -> hobbyService.update(cake.getId(), new SaveHobbyRequest("Bread", null)),
                    HobbyErrorCode.HOBBY_NAME_ALREADY_EXISTS);
            assertThat(cake.getName()).isEqualTo("Cake");
            assertThat(cake.getDescription()).isEqualTo("Cake lovers");
            verify(hobbyRepository, never()).saveAndFlush(any());
        }

        // UTCID04
        @Test
        void update_nullDescription_shouldClearDescription() {
            Hobby cake = hobby("Cake", true);
            givenHobbyFound(cake);
            givenSaveReturnsArgument();

            HobbyResponse response = hobbyService.update(cake.getId(), new SaveHobbyRequest("Cake", null));

            assertThat(response.description()).isNull();
        }

        // UTCID05
        @Test
        void update_unknownId_shouldThrowHobbyNotFound() {
            UUID unknown = UUID.randomUUID();
            when(hobbyRepository.findById(unknown)).thenReturn(Optional.empty());

            assertHobbyException(() -> hobbyService.update(unknown, new SaveHobbyRequest("Cake", null)),
                    HobbyErrorCode.HOBBY_NOT_FOUND);
            verify(hobbyRepository, never()).existsByNameIgnoreCaseAndIdNot(any(), any());
            verify(hobbyRepository, never()).saveAndFlush(any());
        }
    }

    // ================= setActive =================
    @Nested
    class SetActive {

        // UTCID01
        @Test
        void setActive_deactivateActiveHobby_shouldSaveInactiveAndKeepOtherFields() {
            Hobby cake = hobby("Cake", true);
            givenHobbyFound(cake);
            givenSaveReturnsArgument();

            HobbyResponse response = hobbyService.setActive(cake.getId(), false);

            assertThat(response.active()).isFalse();
            assertThat(response.name()).isEqualTo("Cake");
            assertThat(response.description()).isEqualTo("Cake lovers");
            verify(hobbyRepository).saveAndFlush(cake);
        }

        // UTCID02
        @Test
        void setActive_activateInactiveHobby_shouldSaveActive() {
            Hobby cake = hobby("Cake", false);
            givenHobbyFound(cake);
            givenSaveReturnsArgument();

            assertThat(hobbyService.setActive(cake.getId(), true).active()).isTrue();
        }

        // UTCID03
        @Test
        void setActive_unknownId_shouldThrowHobbyNotFound() {
            UUID unknown = UUID.randomUUID();
            when(hobbyRepository.findById(unknown)).thenReturn(Optional.empty());

            assertHobbyException(() -> hobbyService.setActive(unknown, false), HobbyErrorCode.HOBBY_NOT_FOUND);
            verify(hobbyRepository, never()).saveAndFlush(any());
        }
    }
}
