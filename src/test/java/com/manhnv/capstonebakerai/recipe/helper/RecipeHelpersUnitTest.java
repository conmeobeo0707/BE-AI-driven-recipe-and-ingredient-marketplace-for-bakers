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

    @Test
    void ValidateContinuousStepNumbers_UTCID01() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of(1, 2, 3))).doesNotThrowAnyException();
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID02() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of(3, 1, 2))).doesNotThrowAnyException();
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID03() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of(1))).doesNotThrowAnyException();
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID04() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(null)).doesNotThrowAnyException();
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID05() {
        assertThatCode(() -> mediaHelper.validateContinuousStepNumbers(List.of())).doesNotThrowAnyException();
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID06() {
        assertThatThrownBy(() -> mediaHelper.validateContinuousStepNumbers(List.of(1, 2, 2))).hasMessage("Step number already exists in recipe");
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID07() {
        assertThatThrownBy(() -> mediaHelper.validateContinuousStepNumbers(List.of(1, 3))).hasMessage("Step number must be continuous starting from 1");
    }

    @Test
    void ValidateContinuousStepNumbers_UTCID08() {
        assertThatThrownBy(() -> mediaHelper.validateContinuousStepNumbers(List.of(2, 3))).hasMessage("Step number must be continuous starting from 1");
    }

    private final UUID m1 = UUID.randomUUID();
    private final UUID m2 = UUID.randomUUID();

    @Test
    void ValidateUniqueMediaIds_UTCID01() {
        assertThatCode(() -> mediaHelper.validateUniqueMediaIds(List.of(m1, m2))).doesNotThrowAnyException();
    }

    @Test
    void ValidateUniqueMediaIds_UTCID02() {
        assertThatCode(() -> mediaHelper.validateUniqueMediaIds(null)).doesNotThrowAnyException();
    }

    @Test
    void ValidateUniqueMediaIds_UTCID03() {
        assertThatCode(() -> mediaHelper.validateUniqueMediaIds(List.of())).doesNotThrowAnyException();
    }

    @Test
    void ValidateUniqueMediaIds_UTCID04() {
        assertThatThrownBy(() -> mediaHelper.validateUniqueMediaIds(Arrays.asList(m1, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media IDs cannot contain null values");
    }

    @Test
    void ValidateUniqueMediaIds_UTCID05() {
        assertThatThrownBy(() -> mediaHelper.validateUniqueMediaIds(List.of(m1, m1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media IDs cannot contain duplicates");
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

    @Test
    void LoadMediaMap_UTCID01() {
        stubMedia();
        assertThat(mediaHelper.loadMediaMap(Set.of(m1, m2))).containsOnlyKeys(m1, m2);
    }

    @Test
    void LoadMediaMap_UTCID02() {
        stubMedia();
        assertThat(mediaHelper.loadMediaMap(List.of(m1, m1))).containsOnlyKeys(m1);
    }

    @Test
    void LoadMediaMap_UTCID03() {
        assertThat(mediaHelper.loadMediaMap(null)).isEmpty();
        verify(mediaRepository, never()).findAllById(any());
    }

    @Test
    void LoadMediaMap_UTCID04() {
        assertThat(mediaHelper.loadMediaMap(Set.of())).isEmpty();
        verify(mediaRepository, never()).findAllById(any());
    }

    @Test
    void LoadMediaMap_UTCID05() {
        assertThatThrownBy(() -> mediaHelper.loadMediaMap(Arrays.asList(m1, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media IDs cannot contain null values");
    }

    @Test
    void LoadMediaMap_UTCID06() {
        stubMedia();
        UUID m9 = UUID.randomUUID();
        assertThatThrownBy(() -> mediaHelper.loadMediaMap(Set.of(m1, m9)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media not found: [" + m9 + "]");
    }

    @Test
    void ResolveMedia_UTCID01() {
        Map<UUID, Media> map = new HashMap<>(Map.of(m1, media(m1, MediaType.IMAGE, MediaStatus.TEMP)));
        Media result = mediaHelper.resolveMedia(m1, MediaType.IMAGE, map, Set.of());
        assertThat(result.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(result.getTempSince()).isNull();
    }

    @Test
    void ResolveMedia_UTCID02() {
        Map<UUID, Media> map = Map.of(m2, media(m2, MediaType.IMAGE, MediaStatus.ATTACHED));
        assertThat(mediaHelper.resolveMedia(m2, MediaType.IMAGE, map, Set.of(m2)).getStatus()).isEqualTo(MediaStatus.ATTACHED);
    }

    @Test
    void ResolveMedia_UTCID03() {
        assertThatThrownBy(() -> mediaHelper.resolveMedia(m1, MediaType.IMAGE, Map.of(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media not found: " + m1);
    }

    @Test
    void ResolveMedia_UTCID04() {
        Map<UUID, Media> map = Map.of(m1, media(m1, MediaType.IMAGE, MediaStatus.TEMP));
        assertThatThrownBy(() -> mediaHelper.resolveMedia(m1, MediaType.VIDEO, map, Set.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media " + m1 + " must have type VIDEO");
    }

    @Test
    void ResolveMedia_UTCID05() {
        UUID m3 = UUID.randomUUID();
        Map<UUID, Media> map = Map.of(m3, media(m3, MediaType.IMAGE, MediaStatus.ATTACHED));
        assertThatThrownBy(() -> mediaHelper.resolveMedia(m3, MediaType.IMAGE, map, Set.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Media " + m3 + " is already attached to another resource");
    }

    private static RecipeStepEmbeddedRequest embedded(RecipeStepType type, Integer duration) {
        return RecipeStepEmbeddedRequest.builder().stepNumber(1).instruction("x").recipeStepType(type).durationMinutes(duration).build();
    }

    @Test
    void ValidateEmbeddedStepDurations_UTCID01() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(10, 20,
                List.of(embedded(RecipeStepType.PREPARATION, 10), embedded(RecipeStepType.COOKING, 20)))).doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedStepDurations_UTCID02() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(15, 0,
                List.of(embedded(RecipeStepType.PREPARATION, 5), embedded(RecipeStepType.PREPARATION, 10)))).doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedStepDurations_UTCID03() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(10, 20, null)).doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedStepDurations_UTCID04() {
        assertThatCode(() -> durationHelper.validateEmbeddedSteps(null, null,
                List.of(embedded(RecipeStepType.PREPARATION, null), embedded(RecipeStepType.COOKING, null)))).doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedStepDurations_UTCID05() {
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

    @Test
    void ValidateEmbeddedStepDurations_UTCID06() {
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

    @Test
    void ValidateEmbeddedRecipe_UTCID01() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "150")), List.of(tool("2"))), stepWith(2, List.of(ing(flour, "50")), null))))
                .doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID02() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "200")), null)))).doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID03() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")), null))
                .doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID04() {
        assertThatCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "0.5")), null,
                List.of(stepWith(1, List.of(ing(flour, "0.25")), null), stepWith(2, List.of(ing(flour, "0.25")), null))))
                .doesNotThrowAnyException();
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID05() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "150")), null))), RecipeErrorCode.STEP_QUANTITY_MISMATCH);
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID06() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "200"), ing(sugar, "10")), null))), RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID07() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "200")), List.of(tool("3"))))), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID08() {
        assertCode(() -> resourceHelper.validateEmbeddedRecipe(List.of(ing(flour, "200")), List.of(tool("2")),
                List.of(stepWith(1, List.of(ing(flour, "250")), null))), RecipeErrorCode.STEP_QUANTITY_MISMATCH);
    }

    @Test
    void ValidateEmbeddedRecipe_UTCID09() {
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

    @Test
    void ValidateStepAgainstRecipe_UTCID01() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, List.of(flourUse("30")), null))
                .doesNotThrowAnyException();
    }

    @Test
    void ValidateStepAgainstRecipe_UTCID02() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, savedStep.getId(), 1, List.of(flourUse("180")), null))
                .doesNotThrowAnyException();
    }

    @Test
    void ValidateStepAgainstRecipe_UTCID03() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, null, null)).doesNotThrowAnyException();
    }

    @Test
    void ValidateStepAgainstRecipe_UTCID04() {
        stubRecipeUsage();
        assertThatCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, List.of(flourUse("50")), null))
                .doesNotThrowAnyException();
    }

    @Test
    void ValidateStepAgainstRecipe_UTCID05() {
        stubRecipeUsage();
        assertCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, List.of(flourUse("60")), null),
                RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
    }

    @Test
    void ValidateStepAgainstRecipe_UTCID06() {
        stubRecipeUsage();
        assertCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2,
                List.of(new StepIngredientEmbeddedRequest(UUID.randomUUID(), BigDecimal.ONE)), null), RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
    }

    @Test
    void ValidateStepAgainstRecipe_UTCID07() {
        stubRecipeUsage();
        assertCode(() -> resourceHelper.validateStepAgainstRecipe(recipeId, null, 2, null,
                List.of(new StepToolEmbeddedRequest(bowlLink.getId(), new BigDecimal("2")))), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
    }
}
