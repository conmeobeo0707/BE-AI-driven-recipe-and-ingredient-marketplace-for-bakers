package com.manhnv.capstonebakerai.recipe.helper;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.recipe.dto.request.IngredientEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.StepIngredientEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.StepToolEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.ToolEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeHelpersUnitTest {

    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final RecipeMediaHelper mediaHelper = new RecipeMediaHelper(mediaRepository,
            mock(RecipeStepImageRepository.class), mock(MediaCleanupService.class));
    private final RecipeStepDurationHelper durationHelper = new RecipeStepDurationHelper();
    private final RecipeStepIngredientRepository stepIngredientRepository = mock(RecipeStepIngredientRepository.class);
    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final RecipeStepResourceHelper resourceHelper = new RecipeStepResourceHelper(stepIngredientRepository,
            mock(RecipeStepToolRepository.class), recipeIngredientRepository, recipeToolRepository);

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    // UTCID01
    @Test
    void validateContinuousStepNumbers_orderedFromOne_shouldPass() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of(1, 2, 3))).doesNotThrowAnyException();
    }

    // UTCID02
    @Test
    void validateContinuousStepNumbers_unorderedButContinuous_shouldPass() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of(3, 1, 2))).doesNotThrowAnyException();
    }

    // UTCID03
    @Test
    void validateContinuousStepNumbers_singleStepOne_shouldPass() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of(1))).doesNotThrowAnyException();
    }

    // UTCID04
    @Test
    void validateContinuousStepNumbers_null_shouldPass() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(null)).doesNotThrowAnyException();
    }

    // UTCID05
    @Test
    void validateContinuousStepNumbers_emptyList_shouldPass() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of())).doesNotThrowAnyException();
    }

    // UTCID06
    @Test
    void validateContinuousStepNumbers_duplicateNumber_shouldThrowStepNumberExists() {
        assertThatThrownBy(() -> mediaHelper.validateContinuousStepNumbers(List.of(1, 2, 2))).hasMessage("Step number already exists in recipe");
    }

    // UTCID07
    @Test
    void validateContinuousStepNumbers_gapInNumbers_shouldThrowNotContinuous() {
        assertThatThrownBy(() -> mediaHelper.validateContinuousStepNumbers(List.of(1, 3))).hasMessage("Step number must be continuous starting from 1");
    }

    // UTCID08
    @Test
    void validateContinuousStepNumbers_notStartingAtOne_shouldThrowNotContinuous() {
        assertThatThrownBy(() -> mediaHelper.validateContinuousStepNumbers(List.of(2, 3))).hasMessage("Step number must be continuous starting from 1");
    }

    private final UUID m1 = UUID.randomUUID();
    private final UUID m2 = UUID.randomUUID();

    // UTCID01
    @Test
    void validateUniqueMediaIds_distinctIds_shouldPass() {
        assertThatCode(() -> mediaHelper.validateUniqueMediaIds(List.of(m1, m2))).doesNotThrowAnyException();
    }

    // UTCID02
    @Test
    void validateUniqueMediaIds_null_shouldPass() {
        assertThatCode(() -> mediaHelper.validateUniqueMediaIds(null)).doesNotThrowAnyException();
    }

    // UTCID03
    @Test
    void validateUniqueMediaIds_emptyList_shouldPass() {
        assertThatCode(() -> mediaHelper.validateUniqueMediaIds(List.of())).doesNotThrowAnyException();
    }

    // UTCID04
    @Test
    void validateUniqueMediaIds_nullId_shouldThrowNullValues() {
        assertThatThrownBy(() -> mediaHelper.validateUniqueMediaIds(Arrays.asList(m1, null)))
                .isInstanceOf(AppException.class).hasMessage("Media IDs cannot contain null values");
    }

    // UTCID05
    @Test
    void validateUniqueMediaIds_duplicateId_shouldThrowDuplicates() {
        assertThatThrownBy(() -> mediaHelper.validateUniqueMediaIds(List.of(m1, m1)))
                .isInstanceOf(AppException.class).hasMessage("Media IDs cannot contain duplicates");
    }

    private Media media(UUID id, MediaType type, MediaStatus status) {
        return Media.builder().id(id).type(type).status(status).url("https://cdn/x").build();
    }

    private void stubMedia() {
        when(mediaRepository.findAllById(anyCollection())).thenAnswer(inv -> {
            List<Media> result = new ArrayList<>();
            for (Object id : (Iterable<?>) inv.getArgument(0)) {
                if (id.equals(m1)) result.add(media(m1, MediaType.IMAGE, MediaStatus.TEMP));
                if (id.equals(m2)) result.add(media(m2, MediaType.IMAGE, MediaStatus.TEMP));
            }
            return result;
        });
    }

    // UTCID01
    @Test
    void loadMediaMap_existingIds_shouldMapEveryId() {
        stubMedia();
        assertThat(mediaHelper.loadMediaMap(Set.of(m1, m2))).containsOnlyKeys(m1, m2);
    }

    // UTCID02
    @Test
    void loadMediaMap_repeatedId_shouldMapItOnce() {
        stubMedia();
        assertThat(mediaHelper.loadMediaMap(List.of(m1, m1))).containsOnlyKeys(m1);
    }

    // UTCID03
    @Test
    void loadMediaMap_null_shouldReturnEmptyWithoutQuerying() {
        assertThat(mediaHelper.loadMediaMap(null)).isEmpty();
        verify(mediaRepository, never()).findAllById(any());
    }

    // UTCID04
    @Test
    void loadMediaMap_emptySet_shouldReturnEmptyWithoutQuerying() {
        assertThat(mediaHelper.loadMediaMap(Set.of())).isEmpty();
        verify(mediaRepository, never()).findAllById(any());
    }

    // UTCID05
    @Test
    void loadMediaMap_nullId_shouldThrowNullValues() {
        assertThatThrownBy(() -> mediaHelper.loadMediaMap(Arrays.asList(m1, null)))
                .isInstanceOf(AppException.class).hasMessage("Media IDs cannot contain null values");
    }

    // UTCID06
    @Test
    void loadMediaMap_unknownId_shouldThrowMediaNotFound() {
        stubMedia();
        UUID m9 = UUID.randomUUID();
        assertThatThrownBy(() -> mediaHelper.loadMediaMap(Set.of(m1, m9)))
                .isInstanceOf(AppException.class).satisfies(e -> {
                    assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeErrorCode.MEDIA_NOT_FOUND);
                    assertThat(((AppException) e).getData()).isEqualTo(Map.of("mediaIds", List.of(m9)));
                });
    }

    // UTCID01
    @Test
    void resolveMedia_tempMedia_shouldMarkAttached() {
        Map<UUID, Media> map = new HashMap<>(Map.of(m1, media(m1, MediaType.IMAGE, MediaStatus.TEMP)));
        Media result = mediaHelper.resolveMedia(m1, MediaType.IMAGE, map, Set.of());
        assertThat(result.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(result.getTempSince()).isNull();
    }

    // UTCID02
    @Test
    void resolveMedia_mediaAlreadyOnThisResource_shouldStayAttached() {
        Map<UUID, Media> map = Map.of(m2, media(m2, MediaType.IMAGE, MediaStatus.ATTACHED));
        assertThat(mediaHelper.resolveMedia(m2, MediaType.IMAGE, map, Set.of(m2)).getStatus()).isEqualTo(MediaStatus.ATTACHED);
    }

    // UTCID03
    @Test
    void resolveMedia_idNotInMap_shouldThrowMediaNotFound() {
        assertThatThrownBy(() -> mediaHelper.resolveMedia(m1, MediaType.IMAGE, Map.of(), Set.of()))
                .isInstanceOf(AppException.class).satisfies(e -> {
                    assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeErrorCode.MEDIA_NOT_FOUND);
                    assertThat(((AppException) e).getData()).isEqualTo(Map.of("mediaIds", List.of(m1)));
                });
    }

    // UTCID04
    @Test
    void resolveMedia_wrongType_shouldThrowWrongType() {
        Map<UUID, Media> map = Map.of(m1, media(m1, MediaType.IMAGE, MediaStatus.TEMP));
        assertThatThrownBy(() -> mediaHelper.resolveMedia(m1, MediaType.VIDEO, map, Set.of()))
                .isInstanceOf(AppException.class).satisfies(e -> {
                    assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeErrorCode.MEDIA_TYPE_MISMATCH);
                    assertThat(((AppException) e).getData()).isEqualTo(Map.of("mediaIds", List.of(m1), "expectedType", "VIDEO"));
                });
    }

    // UTCID05
    @Test
    void resolveMedia_attachedToAnotherResource_shouldThrowAlreadyAttached() {
        UUID m3 = UUID.randomUUID();
        Map<UUID, Media> map = Map.of(m3, media(m3, MediaType.IMAGE, MediaStatus.ATTACHED));
        assertThatThrownBy(() -> mediaHelper.resolveMedia(m3, MediaType.IMAGE, map, Set.of()))
                .isInstanceOf(AppException.class).satisfies(e -> {
                    assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeErrorCode.MEDIA_ALREADY_ATTACHED);
                    assertThat(((AppException) e).getData()).isEqualTo(Map.of("mediaIds", List.of(m3)));
                });
    }

    private static RecipeStepEmbeddedRequest embedded(RecipeStepType type, Integer duration) {
        return RecipeStepEmbeddedRequest.builder().stepNumber(1).instruction("x").recipeStepType(type).durationMinutes(duration).build();
    }

    // UTCID01
    @Test
    void validateEmbeddedStepDurations_durationsMatchRecipeTimes_shouldPass() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(10, 20,
                List.of(embedded(RecipeStepType.PREPARATION, 10), embedded(RecipeStepType.COOKING, 20)))).doesNotThrowAnyException();
    }

    // UTCID02
    @Test
    void validateEmbeddedStepDurations_severalStepsAddUpToPrepTime_shouldPass() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(15, 0,
                List.of(embedded(RecipeStepType.PREPARATION, 5), embedded(RecipeStepType.PREPARATION, 10)))).doesNotThrowAnyException();
    }

    // UTCID03
    @Test
    void validateEmbeddedStepDurations_noSteps_shouldPass() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(10, 20, null)).doesNotThrowAnyException();
    }

    // UTCID04
    @Test
    void validateEmbeddedStepDurations_noTimesAndNoDurations_shouldPass() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(null, null,
                List.of(embedded(RecipeStepType.PREPARATION, null), embedded(RecipeStepType.COOKING, null)))).doesNotThrowAnyException();
    }

    // UTCID05
    @Test
    void validateEmbeddedStepDurations_prepTimeMismatch_shouldThrowDurationMismatch() {
        assertThatThrownBy(() -> durationHelper.validateEmbeddedSteps(10, null, List.of(embedded(RecipeStepType.PREPARATION, 5))))
                .isInstanceOf(AppException.class)
                .hasMessage("Total durationMinutes of PREPARATION steps (5) must equal prepTimeMinutes (10)")
                .satisfies(e -> {
                    AppException app = (AppException) e;
                    assertThat(app.getErrorCode()).isEqualTo(RecipeErrorCode.STEP_DURATION_MISMATCH);
                    assertThat(app.getErrorCode().getHttpStatus()).isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST);
                    assertThat((java.util.Map<String, Object>) app.getData())
                            .containsEntry("field", "prepTimeMinutes")
                            .containsEntry("stepType", RecipeStepType.PREPARATION)
                            .containsEntry("recipeMinutes", 10)
                            .containsEntry("stepsTotalMinutes", 5);
                });
    }

    // UTCID06
    @Test
    void validateEmbeddedStepDurations_cookTimeMismatch_shouldThrowDurationMismatch() {
        assertThatThrownBy(() -> durationHelper.validateEmbeddedSteps(null, 30, List.of(embedded(RecipeStepType.COOKING, 20))))
                .isInstanceOf(AppException.class)
                .hasMessage("Total durationMinutes of COOKING steps (20) must equal cookTimeMinutes (30)")
                .satisfies(e -> assertThat((java.util.Map<String, Object>) ((AppException) e).getData())
                        .containsEntry("field", "cookTimeMinutes")
                        .containsEntry("stepType", RecipeStepType.COOKING));
    }

    private final UUID flour = UUID.randomUUID();
    private final UUID sugar = UUID.randomUUID();
    private final UUID bowl = UUID.randomUUID();

    private IngredientEmbeddedRequest ing(UUID id, String qty) {
        return new IngredientEmbeddedRequest(id, new BigDecimal(qty));
    }

    private ToolEmbeddedRequest tool(String qty) {
        return new ToolEmbeddedRequest(bowl, new BigDecimal(qty));
    }

    private static RecipeStepEmbeddedRequest stepWith(int number, List<IngredientEmbeddedRequest> ingredients, List<ToolEmbeddedRequest> tools) {
        return RecipeStepEmbeddedRequest.builder().stepNumber(number).instruction("x").recipeStepType(RecipeStepType.COOKING)
                .ingredients(ingredients).tools(tools).build();
    }

    // UTCID01
    @Test
    void validateEmbeddedRecipe_stepsSplitRecipeQuantities_shouldPass() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "150")), List.of(tool("2"))), stepWith(2, List.of(ing(flour, "50")), null))))
                .doesNotThrowAnyException();
    }

    // UTCID02
    @Test
    void validateEmbeddedRecipe_oneStepUsesWholeQuantity_shouldPass() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "200")), null)))).doesNotThrowAnyException();
    }

    // UTCID03
    @Test
    void validateEmbeddedRecipe_noSteps_shouldPass() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")), null))
                .doesNotThrowAnyException();
    }

    // UTCID04
    @Test
    void validateEmbeddedRecipe_decimalQuantitiesAddingUp_shouldPass() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "0.5")), null,
                List.of(stepWith(1, List.of(ing(flour, "0.25")), null), stepWith(2, List.of(ing(flour, "0.25")), null))))
                .doesNotThrowAnyException();
    }

    // UTCID05
    @Test
    void validateEmbeddedRecipe_stepsUseLessThanRecipe_shouldThrowQuantityMismatch() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "150")), null))), RecipeErrorCode.STEP_QUANTITY_MISMATCH);
    }

    // UTCID06
    @Test
    void validateEmbeddedRecipe_stepIngredientNotInRecipe_shouldThrowItemNotInRecipe() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "200"), ing(sugar, "10")), null))), RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
    }

    // UTCID07
    @Test
    void validateEmbeddedRecipe_stepToolAboveRecipe_shouldThrowQuantityExceedsRecipe() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "200")), List.of(tool("3"))))), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
    }

    // UTCID08
    @Test
    void validateEmbeddedRecipe_stepsUseMoreThanRecipe_shouldThrowQuantityMismatch() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "250")), null))), RecipeErrorCode.STEP_QUANTITY_MISMATCH);
    }

    // UTCID09
    @Test
    void validateEmbeddedRecipe_sameIngredientTwice_shouldThrowDuplicateItemIds() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "100"), ing(flour, "100")), null, null),
                RecipeErrorCode.DUPLICATE_ITEM_IDS);
    }

    private final UUID recipeId = UUID.randomUUID();
    private final RecipeIngredient flourLink = RecipeIngredient.builder().id(UUID.randomUUID())
            .recipe(Recipe.builder().id(recipeId).build()).quantity(new BigDecimal("200")).build();
    private final RecipeTool bowlLink = RecipeTool.builder().id(UUID.randomUUID())
            .recipe(Recipe.builder().id(recipeId).build()).quantity(BigDecimal.ONE).build();
    private final RecipeStep savedStep = RecipeStep.builder().id(UUID.randomUUID()).stepNumber(1).build();

    private void stubRecipeUsage() {
        when(recipeIngredientRepository.findByRecipe_Id(recipeId)).thenReturn(List.of(flourLink));
        when(recipeToolRepository.findByRecipe_Id(recipeId)).thenReturn(List.of(bowlLink));
        when(stepIngredientRepository.findByRecipeStep_Recipe_Id(recipeId)).thenReturn(List.of(
                RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(savedStep).recipeIngredient(flourLink)
                        .quantity(new BigDecimal("150")).build()));
    }

    private StepIngredientEmbeddedRequest flourUse(String qty) {
        return new StepIngredientEmbeddedRequest(flourLink.getId(), new BigDecimal(qty));
    }

    // UTCID01
    @Test
    void validateStepAgainstRecipe_newStepWithinRemaining_shouldPass() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, List.of(flourUse("30")), null))
                .doesNotThrowAnyException();
    }

    // UTCID02
    @Test
    void validateStepAgainstRecipe_updatedStepReplacingItsOwnUsage_shouldPass() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, savedStep.getId(), 1, List.of(flourUse("180")), null))
                .doesNotThrowAnyException();
    }

    // UTCID03
    @Test
    void validateStepAgainstRecipe_noResources_shouldPass() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, null, null)).doesNotThrowAnyException();
    }

    // UTCID04
    @Test
    void validateStepAgainstRecipe_exactlyRemainingQuantity_shouldPass() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, List.of(flourUse("50")), null))
                .doesNotThrowAnyException();
    }

    // UTCID05
    @Test
    void validateStepAgainstRecipe_moreThanRemaining_shouldThrowQuantityExceedsRecipe() {
        stubRecipeUsage();
        assertCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, List.of(flourUse("60")), null),
                RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
    }

    // UTCID06
    @Test
    void validateStepAgainstRecipe_ingredientNotInRecipe_shouldThrowItemNotInRecipe() {
        stubRecipeUsage();
        assertCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2,
                List.of(new StepIngredientEmbeddedRequest(UUID.randomUUID(), BigDecimal.ONE)), null), RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
    }

    // UTCID07
    @Test
    void validateStepAgainstRecipe_toolAboveRecipe_shouldThrowQuantityExceedsRecipe() {
        stubRecipeUsage();
        assertCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, null,
                List.of(new StepToolEmbeddedRequest(bowlLink.getId(), new BigDecimal("2")))), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
    }
}
