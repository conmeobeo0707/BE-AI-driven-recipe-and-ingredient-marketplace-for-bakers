package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepUpdateRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.StepIngredientEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.StepToolEmbeddedRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeStepResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.helper.RecipeMediaHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepDurationHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import jakarta.persistence.EntityManager;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeStepServiceImplUnitTest {

    private final RecipeStepRepository stepRepository = mock(RecipeStepRepository.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final RecipeStepImageRepository stepImageRepository = mock(RecipeStepImageRepository.class);
    private final RecipeStepIngredientRepository stepIngredientRepository = mock(RecipeStepIngredientRepository.class);
    private final RecipeStepToolRepository stepToolRepository = mock(RecipeStepToolRepository.class);
    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final MediaCleanupService cleanupService = mock(MediaCleanupService.class);

    private RecipeStepServiceImpl service;
    private final Map<UUID, Media> mediaStore = new HashMap<>();

    private Recipe recipe;
    private RecipeStep s1;
    private RecipeStep s2;
    private RecipeStep s3;
    private RecipeIngredient flourLink;
    private RecipeTool bowlLink;
    private final Pageable pageable = PageRequest.of(0, 10);

    @BeforeEach
    void setUp() {
        service = new RecipeStepServiceImpl(stepRepository, recipeRepository, stepImageRepository,
                new RecipeMediaHelper(mediaRepository, stepImageRepository, cleanupService),
                new RecipeStepResourceHelper(stepIngredientRepository, stepToolRepository, recipeIngredientRepository, recipeToolRepository),
                new RecipeStepDurationHelper());
        ReflectionTestUtils.setField(service, "entityManager", mock(EntityManager.class));
        recipe = Recipe.builder().id(UUID.randomUUID()).title("Bánh flan").prepTimeMinutes(10).cookTimeMinutes(20).build();
        flourLink = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(recipe)
                .ingredient(Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build())
                .quantity(new BigDecimal("200")).unit(MeasurementUnit.builder().id(UUID.randomUUID()).name("g").build()).build();
        bowlLink = RecipeTool.builder().id(UUID.randomUUID()).recipe(recipe)
                .tool(Tool.builder().id(UUID.randomUUID()).name("Tô").build()).quantity(BigDecimal.ONE).build();
        when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.of(recipe));
        when(recipeIngredientRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(flourLink));
        when(recipeToolRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(bowlLink));
        when(recipeIngredientRepository.findById(flourLink.getId())).thenReturn(Optional.of(flourLink));
        when(recipeToolRepository.findById(bowlLink.getId())).thenReturn(Optional.of(bowlLink));
        when(stepRepository.save(any(RecipeStep.class))).thenAnswer(inv -> {
            RecipeStep step = inv.getArgument(0);
            if (step.getId() == null) step.setId(UUID.randomUUID());
            return step;
        });
        when(stepIngredientRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(stepToolRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(stepImageRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(mediaRepository.findAllById(anyCollection())).thenAnswer(inv -> {
            List<Media> found = new ArrayList<>();
            for (Object id : (Collection<?>) inv.getArgument(0)) {
                if (mediaStore.containsKey(id)) found.add(mediaStore.get(id));
            }
            return found;
        });
        TestAuth.beginTx();
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private RecipeStep step(int number, RecipeStepType type, int duration) {
        return RecipeStep.builder().id(UUID.randomUUID()).recipe(recipe).stepNumber(number)
                .instruction("Bước " + number).recipeStepType(type).durationMinutes(duration).build();
    }

    private void twoSteps() {
        s1 = step(1, RecipeStepType.PREPARATION, 10);
        s2 = step(2, RecipeStepType.COOKING, 20);
        when(stepRepository.findByRecipe_IdOrderByStepNumberAsc(recipe.getId())).thenReturn(new ArrayList<>(List.of(s1, s2)));
        when(stepIngredientRepository.findByRecipeStep_Recipe_Id(recipe.getId())).thenReturn(List.of(
                RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(s1).recipeIngredient(flourLink)
                        .quantity(new BigDecimal("150")).build()));
    }

    private void threeSteps() {
        s1 = step(1, RecipeStepType.PREPARATION, 10);
        s2 = step(2, RecipeStepType.COOKING, 20);
        s3 = step(3, RecipeStepType.COOKING, 5);
        when(stepRepository.findByRecipe_IdOrderByStepNumberAsc(recipe.getId())).thenReturn(new ArrayList<>(List.of(s1, s2, s3)));
        for (RecipeStep s : List.of(s1, s2, s3)) {
            when(stepRepository.findById(s.getId())).thenReturn(Optional.of(s));
        }
        when(stepIngredientRepository.findByRecipeStep_Recipe_Id(recipe.getId())).thenReturn(List.of(
                RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(s1).recipeIngredient(flourLink)
                        .quantity(new BigDecimal("100")).build()));
    }

    private Media media(MediaStatus status) {
        Media media = Media.builder().id(UUID.randomUUID()).type(MediaType.IMAGE).status(status).url("https://cdn/i.jpg").build();
        mediaStore.put(media.getId(), media);
        return media;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private RecipeStepRequest.RecipeStepRequestBuilder create(int number, RecipeStepType type, int duration) {
        return RecipeStepRequest.builder().recipeId(recipe.getId()).stepNumber(number).instruction("Nướng bánh")
                .recipeStepType(type).durationMinutes(duration);
    }

    private StepIngredientEmbeddedRequest flour(String qty) {
        return new StepIngredientEmbeddedRequest(flourLink.getId(), new BigDecimal(qty), null);
    }

    private Page<RecipeStep> page(int count) {
        List<RecipeStep> content = new ArrayList<>();
        for (int i = 1; i <= count; i++) content.add(step(i, RecipeStepType.COOKING, 5));
        return new PageImpl<>(content, pageable, count);
    }

    @Test
    void createAndDeleteRecipeStep_personalRecipe_shouldThrowAccessDenied() {
        threeSteps();
        recipe.setRecipeStatus(com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.PERSONAL);
        assertCode(() -> service.createRecipeStep(create(4, RecipeStepType.COOKING, 5).build()),
                RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertCode(() -> service.deleteRecipeStep(s3.getId()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        verify(stepRepository, never()).delete(any());
    }

    @Test
    void getRecipeSteps_customerOrGuest_shouldSeeOnlyPublishedRecipes() {
        threeSteps();
        when(stepRepository.findByRecipe_Id(eq(recipe.getId()), any())).thenReturn(page(3));
        when(stepRepository.findByRecipe_RecipeStatus(eq(com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.PUBLISHED), any()))
                .thenReturn(page(1));
        for (Runnable asCaller : List.<Runnable>of(() -> TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER"), TestAuth::anonymous)) {
            asCaller.run();
            for (var status : List.of(com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.DRAFT,
                    com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.HIDDEN,
                    com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.PERSONAL)) {
                recipe.setRecipeStatus(status);
                assertCode(() -> service.getRecipeStepById(s1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> service.getByRecipeId(recipe.getId(), null, pageable), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
            }
            recipe.setRecipeStatus(com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.PUBLISHED);
            assertThat(service.getRecipeStepById(s1.getId())).isNotNull();
            assertThat(service.getByRecipeId(recipe.getId(), null, pageable).getContent()).hasSize(3);
            assertThat(service.getAllRecipeSteps(null, pageable).getContent()).hasSize(1);
        }
        verify(stepRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void getRecipeSteps_staff_shouldSeeEveryStatus() {
        threeSteps();
        recipe.setRecipeStatus(com.manhnv.capstonebakerai.recipe.enums.RecipeStatus.DRAFT);
        when(stepRepository.findByRecipe_Id(eq(recipe.getId()), any())).thenReturn(page(3));
        assertThat(service.getRecipeStepById(s1.getId())).isNotNull();
        assertThat(service.getByRecipeId(recipe.getId(), null, pageable).getContent()).hasSize(3);
    }

    // UTCID01
    @Test
    void getAllRecipeSteps_noKeyword_shouldReturnAllSteps() {
        when(stepRepository.findAll(any(Pageable.class))).thenReturn(page(3));
        assertThat(service.getAllRecipeSteps(null, pageable).getContent()).hasSize(3);
    }

    // UTCID02
    @Test
    void getAllRecipeSteps_keyword_shouldSearchByInstruction() {
        when(stepRepository.findByInstructionContainingIgnoreCase(eq("Nhào Bột"), any())).thenReturn(page(1));
        assertThat(service.getAllRecipeSteps("Nhào Bột", pageable).getContent()).hasSize(1);
    }

    // UTCID03
    @Test
    void getAllRecipeSteps_keywordWithSpaces_shouldSearchByTrimmedKeyword() {
        when(stepRepository.findByInstructionContainingIgnoreCase(eq("nhào bột"), any())).thenReturn(page(1));
        assertThat(service.getAllRecipeSteps("  nhào bột  ", pageable).getContent()).hasSize(1);
    }

    // UTCID04
    @Test
    void getAllRecipeSteps_emptyKeyword_shouldReturnAllWithoutSearching() {
        when(stepRepository.findAll(any(Pageable.class))).thenReturn(page(3));
        assertThat(service.getAllRecipeSteps("", pageable).getContent()).hasSize(3);
        verify(stepRepository, never()).findByInstructionContainingIgnoreCase(any(), any());
    }

    // UTCID05
    @Test
    void getAllRecipeSteps_keywordWithoutMatch_shouldReturnEmptyPage() {
        when(stepRepository.findByInstructionContainingIgnoreCase(eq("không có"), any())).thenReturn(page(0));
        PageResponse<RecipeStepResponse> result = service.getAllRecipeSteps("không có", pageable);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    // UTCID01
    @Test
    void getRecipeStepById_stepWithResources_shouldReturnIngredientsAndImages() {
        RecipeStep s = step(1, RecipeStepType.COOKING, 5);
        s.setIngredients(List.of(RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(s).recipeIngredient(flourLink).quantity(BigDecimal.TEN).build()));
        s.setTools(List.of());
        s.setImages(List.of(RecipeStepImage.builder().media(media(MediaStatus.ATTACHED)).sortOrder(1).build()));
        when(stepRepository.findById(s.getId())).thenReturn(Optional.of(s));
        RecipeStepResponse response = service.getRecipeStepById(s.getId());
        assertThat(response.getIngredients()).hasSize(1);
        assertThat(response.getImageIds()).hasSize(1);
    }

    // UTCID02
    @Test
    void getRecipeStepById_stepWithoutResources_shouldReturnEmptyLists() {
        RecipeStep s = step(1, RecipeStepType.COOKING, 5);
        when(stepRepository.findById(s.getId())).thenReturn(Optional.of(s));
        RecipeStepResponse response = service.getRecipeStepById(s.getId());
        assertThat(response.getIngredients()).isEmpty();
        assertThat(response.getTools()).isEmpty();
        assertThat(response.getImageIds()).isEmpty();
    }

    // UTCID03
    @Test
    void getRecipeStepById_unknownId_shouldThrowStepNotFound() {
        assertThatThrownBy(() -> service.getRecipeStepById(UUID.randomUUID())).hasMessage("RecipeStep not found");
    }

    // UTCID01
    @Test
    void createRecipeStep_cookingStepWithIngredient_shouldAddStepAndCookTime() {
        twoSteps();
        RecipeStepResponse response = service.createRecipeStep(create(3, RecipeStepType.COOKING, 15)
                .ingredients(List.of(flour("30"))).build());
        assertThat(response.getStepNumber()).isEqualTo(3);
        assertThat(recipe.getCookTimeMinutes()).isEqualTo(35);
    }

    // UTCID02
    @Test
    void createRecipeStep_preparationStep_shouldAddPrepTime() {
        twoSteps();
        service.createRecipeStep(create(3, RecipeStepType.PREPARATION, 5).build());
        assertThat(recipe.getPrepTimeMinutes()).isEqualTo(15);
    }

    // UTCID03
    @Test
    void createRecipeStep_withImages_shouldAttachImages() {
        twoSteps();
        Media m1 = media(MediaStatus.TEMP);
        Media m2 = media(MediaStatus.TEMP);
        service.createRecipeStep(create(3, RecipeStepType.COOKING, 15).imageIds(List.of(m1.getId(), m2.getId())).build());
        assertThat(recipe.getCookTimeMinutes()).isEqualTo(35);
        assertThat(m1.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(m2.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        verify(stepImageRepository).saveAll(anyList());
    }

    // UTCID04
    @Test
    void createRecipeStep_exactlyRemainingIngredient_shouldSaveStepIngredients() {
        twoSteps();
        service.createRecipeStep(create(3, RecipeStepType.COOKING, 15).ingredients(List.of(flour("50"))).build());
        assertThat(recipe.getCookTimeMinutes()).isEqualTo(35);
        verify(stepIngredientRepository).saveAll(anyList());
    }

    // UTCID05
    @Test
    void createRecipeStep_unknownRecipe_shouldThrowRecipeNotFound() {
        twoSteps();
        assertThatThrownBy(() -> service.createRecipeStep(create(3, RecipeStepType.COOKING, 15).recipeId(UUID.randomUUID()).build()))
                .hasMessage("Recipe not found");
        verify(stepRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void createRecipeStep_existingStepNumber_shouldThrowStepNumberExists() {
        twoSteps();
        assertThatThrownBy(() -> service.createRecipeStep(create(2, RecipeStepType.COOKING, 15).build()))
                .hasMessage("Step number already exists in recipe");
        verify(stepRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void createRecipeStep_stepNumberWithGap_shouldThrowNotContinuous() {
        twoSteps();
        assertThatThrownBy(() -> service.createRecipeStep(create(5, RecipeStepType.COOKING, 15).build()))
                .hasMessage("Step number must be continuous starting from 1");
        verify(stepRepository, never()).save(any());
    }

    // UTCID08
    @Test
    void createRecipeStep_ingredientAboveRemaining_shouldThrowQuantityExceedsRecipe() {
        twoSteps();
        assertCode(() -> service.createRecipeStep(create(3, RecipeStepType.COOKING, 15).ingredients(List.of(flour("60"))).build()),
                RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepRepository, never()).save(any());
    }

    // UTCID09
    @Test
    void createRecipeStep_ingredientNotInRecipe_shouldThrowItemNotInRecipe() {
        twoSteps();
        assertCode(() -> service.createRecipeStep(create(3, RecipeStepType.COOKING, 15)
                        .ingredients(List.of(new StepIngredientEmbeddedRequest(UUID.randomUUID(), BigDecimal.ONE, null))).build()),
                RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
        verify(stepRepository, never()).save(any());
    }

    // UTCID10
    @Test
    void createRecipeStep_toolAboveRecipe_shouldThrowQuantityExceedsRecipe() {
        twoSteps();
        assertCode(() -> service.createRecipeStep(create(3, RecipeStepType.COOKING, 15)
                        .tools(List.of(new StepToolEmbeddedRequest(bowlLink.getId(), new BigDecimal("2"), null))).build()),
                RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepRepository, never()).save(any());
    }

    // UTCID11
    @Test
    void createRecipeStep_unknownImage_shouldThrowMediaNotFound() {
        twoSteps();
        assertThatThrownBy(() -> service.createRecipeStep(create(3, RecipeStepType.COOKING, 15).imageIds(List.of(UUID.randomUUID())).build()))
                .isInstanceOf(AppException.class).hasMessageStartingWith("Media not found");
        verify(stepRepository, never()).save(any());
    }

    private Media m1;

    private RecipeStepUpdateRequest.RecipeStepUpdateRequestBuilder update(int number) {
        threeSteps();
        m1 = media(MediaStatus.ATTACHED);
        when(stepImageRepository.findMediaIdsByRecipeStepId(s2.getId())).thenReturn(List.of(m1.getId()));
        return RecipeStepUpdateRequest.builder().stepNumber(number).instruction("Hướng dẫn mới")
                .recipeStepType(RecipeStepType.COOKING).durationMinutes(20).imageIds(List.of(m1.getId()));
    }

    // UTCID01
    @Test
    void updateRecipeStep_sameImages_shouldUpdateStepAndKeepImages() {
        RecipeStepUpdateRequest request = update(2).build();
        RecipeStepResponse response = service.updateRecipeStep(s2.getId(), request);
        assertThat(response.getInstruction()).isEqualTo("Hướng dẫn mới");
        assertThat(m1.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        verify(recipeRepository).save(recipe);
    }

    // UTCID02
    @Test
    void updateRecipeStep_replacedImage_shouldAttachNewAndDeleteOld() {
        RecipeStepUpdateRequest.RecipeStepUpdateRequestBuilder builder = update(2);
        Media m2 = media(MediaStatus.TEMP);
        service.updateRecipeStep(s2.getId(), builder.imageIds(List.of(m2.getId())).build());
        assertThat(m1.getStatus()).isEqualTo(MediaStatus.DELETING);
        assertThat(m2.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(m1.getId());
    }

    // UTCID03
    @Test
    void updateRecipeStep_emptyImageList_shouldDeleteOldImages() {
        RecipeStepUpdateRequest request = update(2).imageIds(List.of()).build();
        service.updateRecipeStep(s2.getId(), request);
        assertThat(m1.getStatus()).isEqualTo(MediaStatus.DELETING);
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(m1.getId());
    }

    // UTCID04
    @Test
    void updateRecipeStep_withinRecipeQuantity_shouldSaveStepIngredients() {
        RecipeStepUpdateRequest request = update(2).ingredients(List.of(flour("100"))).build();
        service.updateRecipeStep(s2.getId(), request);
        verify(stepIngredientRepository).saveAll(anyList());
        verify(recipeRepository).save(recipe);
    }

    // UTCID05
    @Test
    void updateRecipeStep_unknownId_shouldThrowStepNotFound() {
        RecipeStepUpdateRequest request = update(2).build();
        assertThatThrownBy(() -> service.updateRecipeStep(UUID.randomUUID(), request)).hasMessage("RecipeStep not found");
        verify(stepRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void updateRecipeStep_numberOfAnotherStep_shouldThrowStepNumberExists() {
        RecipeStepUpdateRequest request = update(3).build();
        assertThatThrownBy(() -> service.updateRecipeStep(s2.getId(), request)).hasMessage("Step number already exists in recipe");
        verify(stepRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void updateRecipeStep_stepNumberWithGap_shouldThrowNotContinuous() {
        RecipeStepUpdateRequest request = update(5).build();
        assertThatThrownBy(() -> service.updateRecipeStep(s2.getId(), request)).hasMessage("Step number must be continuous starting from 1");
        verify(stepRepository, never()).save(any());
    }

    // UTCID08
    @Test
    void updateRecipeStep_ingredientAboveRecipe_shouldThrowQuantityExceedsRecipe() {
        RecipeStepUpdateRequest request = update(2).ingredients(List.of(flour("120"))).build();
        assertCode(() -> service.updateRecipeStep(s2.getId(), request), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepRepository, never()).save(any());
    }

    // UTCID09
    @Test
    void updateRecipeStep_duplicateImageIds_shouldThrowDuplicates() {
        RecipeStepUpdateRequest.RecipeStepUpdateRequestBuilder builder = update(2);
        Media m2 = media(MediaStatus.TEMP);
        assertThatThrownBy(() -> service.updateRecipeStep(s2.getId(), builder.imageIds(List.of(m2.getId(), m2.getId())).build()))
                .isInstanceOf(AppException.class).hasMessage("Media IDs cannot contain duplicates");
        verify(stepRepository, never()).save(any());
    }

    // UTCID01
    @Test
    void deleteRecipeStep_lastStepWithImages_shouldDeleteStepAndImages() {
        threeSteps();
        Media a = media(MediaStatus.ATTACHED);
        Media b = media(MediaStatus.ATTACHED);
        when(stepImageRepository.findMediaIdsByRecipeStepId(s3.getId())).thenReturn(List.of(a.getId(), b.getId()));
        service.deleteRecipeStep(s3.getId());
        verify(stepRepository).delete(s3);
        assertThat(recipe.getCookTimeMinutes()).isEqualTo(20);
        assertThat(a.getStatus()).isEqualTo(MediaStatus.DELETING);
        assertThat(b.getStatus()).isEqualTo(MediaStatus.DELETING);
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(a.getId());
        verify(cleanupService).deleteIfTempOrDeleting(b.getId());
    }

    // UTCID02
    @Test
    void deleteRecipeStep_lastStepWithoutImages_shouldDeleteStepAndSyncTimes() {
        threeSteps();
        when(stepImageRepository.findMediaIdsByRecipeStepId(s3.getId())).thenReturn(List.of());
        service.deleteRecipeStep(s3.getId());
        verify(stepRepository).delete(s3);
        verify(recipeRepository).save(recipe);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    // UTCID03
    @Test
    void deleteRecipeStep_onlyStep_shouldClearRecipeTimes() {
        s1 = step(1, RecipeStepType.PREPARATION, 10);
        when(stepRepository.findById(s1.getId())).thenReturn(Optional.of(s1));
        when(stepRepository.findByRecipe_IdOrderByStepNumberAsc(recipe.getId())).thenReturn(List.of(s1));
        service.deleteRecipeStep(s1.getId());
        verify(stepRepository).delete(s1);
        assertThat(recipe.getPrepTimeMinutes()).isNull();
        assertThat(recipe.getCookTimeMinutes()).isNull();
    }

    // UTCID04
    @Test
    void deleteRecipeStep_middleStep_shouldThrowNotContinuous() {
        threeSteps();
        assertThatThrownBy(() -> service.deleteRecipeStep(s2.getId())).hasMessage("Step number must be continuous starting from 1");
        verify(stepRepository, never()).delete(any());
    }

    // UTCID05
    @Test
    void deleteRecipeStep_unknownId_shouldThrowStepNotFound() {
        assertThatThrownBy(() -> service.deleteRecipeStep(UUID.randomUUID())).hasMessage("RecipeStep not found");
        verify(stepRepository, never()).delete(any());
    }

    // UTCID01
    @Test
    void getStepsByRecipeId_noKeyword_shouldReturnStepsOfRecipe() {
        when(stepRepository.findByRecipe_Id(eq(recipe.getId()), any())).thenReturn(page(3));
        assertThat(service.getByRecipeId(recipe.getId(), null, pageable).getContent()).hasSize(3);
    }

    // UTCID02
    @Test
    void getStepsByRecipeId_keyword_shouldSearchByInstruction() {
        when(stepRepository.findByRecipe_IdAndInstructionContainingIgnoreCase(eq(recipe.getId()), eq("NƯỚNG"), any())).thenReturn(page(1));
        assertThat(service.getByRecipeId(recipe.getId(), "NƯỚNG", pageable).getContent()).hasSize(1);
    }

    // UTCID03
    @Test
    void getStepsByRecipeId_blankKeyword_shouldReturnAllWithoutSearching() {
        when(stepRepository.findByRecipe_Id(eq(recipe.getId()), any())).thenReturn(page(3));
        assertThat(service.getByRecipeId(recipe.getId(), "   ", pageable).getContent()).hasSize(3);
        verify(stepRepository, never()).findByRecipe_IdAndInstructionContainingIgnoreCase(any(), any(), any());
    }

    // UTCID04
    @Test
    void getStepsByRecipeId_unknownRecipe_shouldReturnEmptyPage() {
        UUID unknown = UUID.randomUUID();
        when(stepRepository.findByRecipe_Id(eq(unknown), any())).thenReturn(page(0));
        assertThat(service.getByRecipeId(unknown, null, pageable).getContent()).isEmpty();
    }
}
