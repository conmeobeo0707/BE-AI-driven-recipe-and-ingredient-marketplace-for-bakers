package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.catalog.service.impl.IngredientAliasServiceImpl;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientAliasResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.SaveIngredientAliasRequest;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.exception.IngredientAliasErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for IngredientAliasService (manage the alternative names of an ingredient).
 * Each nested class matches one sheet in Report5_Unit Test:
 * "GetIngredientAliases", "AddIngredientAlias", "UpdateIngredientAlias", "DeleteIngredientAlias",
 * "AddIngredientAliasesBatch", "EnsureIngredientNameAvailable", "ValidateIngredientName".
 */
@ExtendWith(MockitoExtension.class)
public class IngredientAliasServiceTest {

    @Mock IngredientAliasRepository aliasRepository;
    @Mock IngredientRepository ingredientRepository;
    @Spy IngredientNormalizer normalizer = new IngredientNormalizer();

    @InjectMocks IngredientAliasServiceImpl service;

    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Ingredient sugar = Ingredient.builder().id(UUID.randomUUID()).name("Đường").build();

    private static IngredientAlias alias(Ingredient ingredient, String name, String normalized) {
        IngredientAlias alias = new IngredientAlias();
        alias.setId(UUID.randomUUID());
        alias.setIngredient(ingredient);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        return alias;
    }

    private void saveReturnsArgument() {
        when(aliasRepository.saveAndFlush(any(IngredientAlias.class))).thenAnswer(invocation -> {
            IngredientAlias saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });
    }

    private static String repeat(char c, int times) {
        return String.valueOf(c).repeat(times);
    }

    @Nested
    class GetAliases {

        // UTCID01
        @Test
        void getAliases_ingredientWithAliases_shouldReturnThemInRepositoryOrder() {
            IngredientAlias all = alias(flour, "All-purpose flour", "all purpose flour");
            IngredientAlias plain = alias(flour, "Flour", "flour");
            when(ingredientRepository.findById(flour.getId())).thenReturn(Optional.of(flour));
            when(aliasRepository.findAllByIngredient_IdOrderByAliasAsc(flour.getId())).thenReturn(List.of(all, plain));

            List<IngredientAliasResponse> result = service.getAliases(flour.getId());

            assertThat(result).extracting(IngredientAliasResponse::alias).containsExactly("All-purpose flour", "Flour");
            assertThat(result).allSatisfy(response -> assertThat(response.ingredientId()).isEqualTo(flour.getId()));
        }

        // UTCID02
        @Test
        void getAliases_ingredientWithoutAliases_shouldReturnEmptyList() {
            when(ingredientRepository.findById(flour.getId())).thenReturn(Optional.of(flour));
            when(aliasRepository.findAllByIngredient_IdOrderByAliasAsc(flour.getId())).thenReturn(List.of());

            assertThat(service.getAliases(flour.getId())).isEmpty();
        }

        // UTCID03
        @Test
        void getAliases_ingredientNotFound_shouldThrowIngredientNotFound() {
            UUID missing = UUID.randomUUID();
            when(ingredientRepository.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getAliases(missing))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
            verifyNoInteractions(aliasRepository);
        }
    }

    @Nested
    class Add {

        private void givenFlourExists() {
            when(ingredientRepository.findById(flour.getId())).thenReturn(Optional.of(flour));
        }

        // UTCID01
        @Test
        void add_newAlias_shouldTrimNameLowercaseLanguageAndSave() {
            givenFlourExists();
            when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            saveReturnsArgument();

            IngredientAliasResponse result = service.add(flour.getId(), new SaveIngredientAliasRequest("  Flour  ", "EN"));

            assertThat(result.ingredientId()).isEqualTo(flour.getId());
            assertThat(result.alias()).isEqualTo("Flour");
            assertThat(result.normalizedAlias()).isEqualTo("flour");
            assertThat(result.languageCode()).isEqualTo("en");
            verify(aliasRepository).lockNameRegistry();
        }

        // UTCID02
        @Test
        void add_blankLanguageCode_shouldStoreNullLanguage() {
            givenFlourExists();
            when(aliasRepository.findByNormalizedAlias("bột mì đa dụng")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            saveReturnsArgument();

            IngredientAliasResponse result = service.add(flour.getId(), new SaveIngredientAliasRequest("Bột mì đa dụng", " "));

            assertThat(result.normalizedAlias()).isEqualTo("bột mì đa dụng");
            assertThat(result.languageCode()).isNull();
        }

        // UTCID03
        @Test
        void add_ingredientNotFound_shouldThrowIngredientNotFound() {
            UUID missing = UUID.randomUUID();
            when(ingredientRepository.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.add(missing, new SaveIngredientAliasRequest("Flour", "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID04
        @Test
        void add_nameWithoutLettersOrDigits_shouldThrowInvalidIngredientName() {
            givenFlourExists();

            assertThatThrownBy(() -> service.add(flour.getId(), new SaveIngredientAliasRequest("!!!", "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID05
        @Test
        void add_aliasAlreadyOnSameIngredient_shouldThrowAliasAlreadyExists() {
            givenFlourExists();
            when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.of(alias(flour, "Flour", "flour")));

            assertThatThrownBy(() -> service.add(flour.getId(), new SaveIngredientAliasRequest("FLOUR", "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.ALIAS_ALREADY_EXISTS);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID06
        @Test
        void add_aliasOfAnotherIngredient_shouldThrowNameAlreadyInUse() {
            givenFlourExists();
            when(aliasRepository.findByNormalizedAlias("sugar")).thenReturn(Optional.of(alias(sugar, "Sugar", "sugar")));

            assertThatThrownBy(() -> service.add(flour.getId(), new SaveIngredientAliasRequest("Sugar", "en")))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> assertThat(((AppException) e).getData()).isEqualTo(Map.of("names", List.of("Sugar"))))
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID07
        @Test
        void add_nameOfAnotherSharedIngredient_shouldThrowNameAlreadyInUse() {
            givenFlourExists();
            when(aliasRepository.findByNormalizedAlias("đường")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatThrownBy(() -> service.add(flour.getId(), new SaveIngredientAliasRequest("đường", "vi")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID08
        @Test
        void add_uniqueConstraintViolatedOnSave_shouldThrowNameAlreadyInUse() {
            givenFlourExists();
            when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            when(aliasRepository.saveAndFlush(any(IngredientAlias.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_ingredient_aliases_normalized_alias"));

            assertThatThrownBy(() -> service.add(flour.getId(), new SaveIngredientAliasRequest("Flour", "en")))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> assertThat(((AppException) e).getData()).isEqualTo(Map.of("names", List.of("Flour"))))
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        }
    }

    @Nested
    class Update {

        private final IngredientAlias existing = alias(flour, "Flour", "flour");

        private void givenAliasExists() {
            when(ingredientRepository.findById(flour.getId())).thenReturn(Optional.of(flour));
            when(aliasRepository.findByIdAndIngredient_Id(existing.getId(), flour.getId())).thenReturn(Optional.of(existing));
        }

        // UTCID01
        @Test
        void update_newName_shouldChangeAliasNormalizedNameAndLanguage() {
            givenAliasExists();
            when(aliasRepository.findByNormalizedAlias("wheat flour")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            saveReturnsArgument();

            IngredientAliasResponse result = service.update(flour.getId(), existing.getId(),
                    new SaveIngredientAliasRequest(" Wheat Flour ", "EN-US"));

            assertThat(result.id()).isEqualTo(existing.getId());
            assertThat(result.alias()).isEqualTo("Wheat Flour");
            assertThat(result.normalizedAlias()).isEqualTo("wheat flour");
            assertThat(result.languageCode()).isEqualTo("en-us");
            verify(aliasRepository).lockNameRegistry();
        }

        // UTCID02
        @Test
        void update_sameNameDifferentCase_shouldBeAllowedBecauseItIsTheSameAlias() {
            givenAliasExists();
            when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.of(existing));
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            saveReturnsArgument();

            IngredientAliasResponse result = service.update(flour.getId(), existing.getId(),
                    new SaveIngredientAliasRequest("FLOUR", null));

            assertThat(result.alias()).isEqualTo("FLOUR");
            assertThat(result.languageCode()).isNull();
        }

        // UTCID03
        @Test
        void update_ingredientNotFound_shouldThrowIngredientNotFound() {
            UUID missing = UUID.randomUUID();
            when(ingredientRepository.findById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.update(missing, existing.getId(), new SaveIngredientAliasRequest("Flour", "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
        }

        // UTCID04
        @Test
        void update_aliasNotOfThisIngredient_shouldThrowAliasNotFound() {
            UUID otherAliasId = UUID.randomUUID();
            when(ingredientRepository.findById(flour.getId())).thenReturn(Optional.of(flour));
            when(aliasRepository.findByIdAndIngredient_Id(otherAliasId, flour.getId())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.update(flour.getId(), otherAliasId, new SaveIngredientAliasRequest("Flour", "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.ALIAS_NOT_FOUND);
        }

        // UTCID05
        @Test
        void update_nameLongerThan150Characters_shouldThrowInvalidIngredientName() {
            givenAliasExists();

            assertThatThrownBy(() -> service.update(flour.getId(), existing.getId(),
                    new SaveIngredientAliasRequest(repeat('a', 151), "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
            assertThat(existing.getAlias()).isEqualTo("Flour");
        }

        // UTCID06
        @Test
        void update_nameOfAnotherAliasOfSameIngredient_shouldThrowAliasAlreadyExists() {
            givenAliasExists();
            when(aliasRepository.findByNormalizedAlias("plain flour"))
                    .thenReturn(Optional.of(alias(flour, "Plain flour", "plain flour")));

            assertThatThrownBy(() -> service.update(flour.getId(), existing.getId(),
                    new SaveIngredientAliasRequest("Plain flour", "en")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.ALIAS_ALREADY_EXISTS);
            assertThat(existing.getAlias()).isEqualTo("Flour");
        }

        // UTCID07
        @Test
        void update_nameOfAnotherSharedIngredient_shouldThrowNameAlreadyInUse() {
            givenAliasExists();
            when(aliasRepository.findByNormalizedAlias("đường")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatThrownBy(() -> service.update(flour.getId(), existing.getId(),
                    new SaveIngredientAliasRequest("Đường", "vi")))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
            verify(aliasRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Delete {

        // UTCID01
        @Test
        void delete_aliasOfIngredient_shouldDeleteAndFlush() {
            IngredientAlias existing = alias(flour, "Flour", "flour");
            when(aliasRepository.findByIdAndIngredient_Id(existing.getId(), flour.getId())).thenReturn(Optional.of(existing));

            service.delete(flour.getId(), existing.getId());

            verify(aliasRepository).lockNameRegistry();
            verify(aliasRepository).delete(existing);
            verify(aliasRepository).flush();
        }

        // UTCID02
        @Test
        void delete_aliasNotOfThisIngredient_shouldThrowAliasNotFound() {
            UUID aliasId = UUID.randomUUID();
            when(aliasRepository.findByIdAndIngredient_Id(aliasId, flour.getId())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.delete(flour.getId(), aliasId))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.ALIAS_NOT_FOUND);
            verify(aliasRepository, never()).delete(any());
        }
    }

    @Nested
    class AddAll {

        private List<IngredientAlias> savedAliases() {
            ArgumentCaptor<IngredientAlias> captor = ArgumentCaptor.forClass(IngredientAlias.class);
            verify(aliasRepository, atLeastOnce()).saveAndFlush(captor.capture());
            return captor.getAllValues();
        }

        // UTCID01
        @Test
        void addAll_nullRequests_shouldReturnEmptyWithoutLocking() {
            assertThat(service.addAll(flour, null)).isEmpty();
            verifyNoInteractions(aliasRepository, ingredientRepository);
        }

        // UTCID02
        @Test
        void addAll_emptyRequests_shouldReturnEmptyWithoutLocking() {
            assertThat(service.addAll(flour, List.of())).isEmpty();
            verifyNoInteractions(aliasRepository, ingredientRepository);
        }

        // UTCID03
        @Test
        void addAll_twoNewNames_shouldSaveBothInRequestOrder() {
            when(aliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            saveReturnsArgument();

            List<IngredientAliasResponse> result = service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest(" Flour ", "EN"),
                    new SaveIngredientAliasRequest("Bột làm bánh", null)));

            assertThat(result).extracting(IngredientAliasResponse::alias).containsExactly("Flour", "Bột làm bánh");
            assertThat(result).extracting(IngredientAliasResponse::normalizedAlias).containsExactly("flour", "bột làm bánh");
            assertThat(result).extracting(IngredientAliasResponse::languageCode).containsExactly("en", null);
            verify(aliasRepository).lockNameRegistry();
        }

        // UTCID04
        @Test
        void addAll_sameNameTwiceInRequest_shouldThrowDuplicateNamesInRequest() {
            assertThatThrownBy(() -> service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest("Flour", "en"),
                    new SaveIngredientAliasRequest(" FLOUR ", "en"))))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> assertThat(((AppException) e).getData()).isEqualTo(Map.of("names", List.of("FLOUR"))))
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.DUPLICATE_NAMES_IN_REQUEST);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID05
        @Test
        void addAll_invalidNameInRequest_shouldThrowInvalidIngredientName() {
            assertThatThrownBy(() -> service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest("Flour", "en"),
                    new SaveIngredientAliasRequest("   ", "en"))))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID06
        @Test
        void addAll_ownNameAndOwnExistingAlias_shouldBeSkipped() {
            when(aliasRepository.findAllByNormalizedAliasIn(anyCollection()))
                    .thenReturn(List.of(alias(flour, "Flour", "flour")));
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));
            saveReturnsArgument();

            List<IngredientAliasResponse> result = service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest("BỘT MÌ", "vi"),
                    new SaveIngredientAliasRequest("Flour", "en"),
                    new SaveIngredientAliasRequest("Wheat flour", "en")));

            assertThat(result).extracting(IngredientAliasResponse::alias).containsExactly("Wheat flour");
            assertThat(savedAliases()).hasSize(1);
        }

        // UTCID07
        @Test
        void addAll_everyNameAlreadyOwned_shouldReturnEmptyAndSaveNothing() {
            when(aliasRepository.findAllByNormalizedAliasIn(anyCollection()))
                    .thenReturn(List.of(alias(flour, "Flour", "flour")));
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            List<IngredientAliasResponse> result = service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest("Bột mì", "vi"),
                    new SaveIngredientAliasRequest("Flour", "en")));

            assertThat(result).isEmpty();
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID08
        @Test
        void addAll_nameIsAliasOfAnotherIngredient_shouldThrowNameAlreadyInUseAndSaveNothing() {
            when(aliasRepository.findAllByNormalizedAliasIn(anyCollection()))
                    .thenReturn(List.of(alias(sugar, "Sugar", "sugar")));
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatThrownBy(() -> service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest("Flour", "en"),
                    new SaveIngredientAliasRequest(" Sugar ", "en"))))
                    .isInstanceOf(AppException.class)
                    // Only the taken name, not the ingredient's own one sent with it.
                    .satisfies(e -> assertThat(((AppException) e).getData()).isEqualTo(Map.of("names", List.of("Sugar"))))
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
            verify(aliasRepository, never()).saveAndFlush(any());
        }

        // UTCID09
        @Test
        void addAll_nameOfAnotherSharedIngredient_shouldThrowNameAlreadyInUseAndSaveNothing() {
            when(aliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatThrownBy(() -> service.addAll(flour, List.of(
                    new SaveIngredientAliasRequest("Flour", "en"),
                    new SaveIngredientAliasRequest("ĐƯỜNG", "vi"))))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> assertThat(((AppException) e).getData()).isEqualTo(Map.of("names", List.of("ĐƯỜNG"))))
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
            verify(aliasRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class EnsureIngredientNameAvailable {

        // UTCID01
        @Test
        void ensureIngredientNameAvailable_unusedName_shouldPass() {
            when(aliasRepository.findByNormalizedAlias("bo")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatCode(() -> service.ensureIngredientNameAvailable("bo", null)).doesNotThrowAnyException();
        }

        // UTCID02
        @Test
        void ensureIngredientNameAvailable_ownNameAndOwnAliasOnUpdate_shouldPass() {
            when(aliasRepository.findByNormalizedAlias("bột mì")).thenReturn(Optional.of(alias(flour, "Bột mì", "bột mì")));
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatCode(() -> service.ensureIngredientNameAvailable("bột mì", flour.getId())).doesNotThrowAnyException();
        }

        // UTCID03
        @Test
        void ensureIngredientNameAvailable_aliasOfAnotherIngredient_shouldThrowNameAlreadyInUse() {
            when(aliasRepository.findByNormalizedAlias("sugar")).thenReturn(Optional.of(alias(sugar, "Sugar", "sugar")));

            assertThatThrownBy(() -> service.ensureIngredientNameAvailable("sugar", flour.getId()))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        }

        // UTCID04
        @Test
        void ensureIngredientNameAvailable_nameOfAnotherSharedIngredient_shouldThrowNameAlreadyInUse() {
            when(aliasRepository.findByNormalizedAlias("đường")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatThrownBy(() -> service.ensureIngredientNameAvailable("đường", flour.getId()))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        }

        // UTCID05
        @Test
        void ensureIngredientNameAvailable_newIngredientWithExistingName_shouldThrowNameAlreadyInUse() {
            when(aliasRepository.findByNormalizedAlias("bột mì")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatThrownBy(() -> service.ensureIngredientNameAvailable("bột mì", null))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        }

        // UTCID06
        @Test
        void ensureIngredientNameAvailable_sameNameWithoutDiacritics_shouldPass() {
            when(aliasRepository.findByNormalizedAlias("bot mi")).thenReturn(Optional.empty());
            when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar));

            assertThatCode(() -> service.ensureIngredientNameAvailable("bot mi", null)).doesNotThrowAnyException();
        }
    }

    @Nested
    class ValidName {

        private void assertInvalid(String name) {
            assertThatThrownBy(() -> service.validName(name))
                    .isInstanceOf(AppException.class)
                    .extracting("errorCode").isEqualTo(IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        }

        // UTCID01
        @Test
        void validName_nameWithSpaces_shouldReturnTrimmedName() {
            assertThat(service.validName("  Bột mì  ")).isEqualTo("Bột mì");
        }

        // UTCID02
        @Test
        void validName_null_shouldThrowInvalidIngredientName() {
            assertInvalid(null);
        }

        // UTCID03
        @Test
        void validName_blank_shouldThrowInvalidIngredientName() {
            assertInvalid("   ");
        }

        // UTCID04
        @Test
        void validName_onlySymbols_shouldThrowInvalidIngredientName() {
            assertInvalid("@#$%");
        }

        // UTCID05
        @Test
        void validName_exactly150CharactersAfterTrim_shouldBeAccepted() {
            String name = repeat('a', 150);

            assertThat(service.validName("  " + name + "  ")).isEqualTo(name);
        }

        // UTCID06
        @Test
        void validName_151Characters_shouldThrowInvalidIngredientName() {
            assertInvalid(repeat('a', 151));
        }
    }
}
