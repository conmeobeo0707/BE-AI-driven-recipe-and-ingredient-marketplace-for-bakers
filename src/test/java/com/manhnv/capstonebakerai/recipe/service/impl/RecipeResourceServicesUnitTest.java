package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeIngredientRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepIngredientRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepToolRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeToolRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeIngredientResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeStepIngredientResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeStepToolResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeToolResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepTool;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeResourceServicesUnitTest {

    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final RecipeStepIngredientRepository stepIngredientRepository = mock(RecipeStepIngredientRepository.class);
    private final RecipeStepToolRepository stepToolRepository = mock(RecipeStepToolRepository.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final RecipeStepRepository stepRepository = mock(RecipeStepRepository.class);
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final CatalogItemResolver catalogItemResolver = new CatalogItemResolver(ingredientRepository, toolRepository,
            unitRepository, mock(MeasurementUnitAliasRepository.class), new IngredientNormalizer());
    private final RecipeStepResourceHelper helper = new RecipeStepResourceHelper(stepIngredientRepository, stepToolRepository,
            recipeIngredientRepository, recipeToolRepository);

    private final RecipeIngredientServiceImpl ingredientService = new RecipeIngredientServiceImpl(recipeIngredientRepository,
            recipeRepository, catalogItemResolver, helper);
    private final RecipeToolServiceImpl toolService = new RecipeToolServiceImpl(recipeToolRepository, recipeRepository, catalogItemResolver, helper);
    private final RecipeStepIngredientServiceImpl stepIngredientService = new RecipeStepIngredientServiceImpl(stepIngredientRepository, stepRepository, helper);
    private final RecipeStepToolServiceImpl stepToolService = new RecipeStepToolServiceImpl(stepToolRepository, stepRepository, helper);

    private final Recipe recipe = Recipe.builder().id(UUID.randomUUID()).title("R").build();
    private final Recipe recipe2 = Recipe.builder().id(UUID.randomUUID()).title("R2").build();
    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Flour").build();
    private final Ingredient sugar = Ingredient.builder().id(UUID.randomUUID()).name("Sugar").build();
    private final Tool bowl = Tool.builder().id(UUID.randomUUID()).name("Bowl").build();
    private final Tool whisk = Tool.builder().id(UUID.randomUUID()).name("Whisk").build();
    private final MeasurementUnit gram = MeasurementUnit.builder().id(UUID.randomUUID()).name("g").build();
    private RecipeIngredient flourLink;
    private RecipeIngredient sugarLink;
    private RecipeTool bowlLink;
    private RecipeTool whiskLink;
    private RecipeStep step1;
    private RecipeStep step2;

    @BeforeEach
    void setUp() {
        flourLink = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(recipe).ingredient(flour)
                .quantity(new BigDecimal("200")).unit(gram).build();
        sugarLink = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(recipe).ingredient(sugar)
                .quantity(new BigDecimal("50")).unit(gram).build();
        bowlLink = RecipeTool.builder().id(UUID.randomUUID()).recipe(recipe).tool(bowl).quantity(new BigDecimal("2")).build();
        whiskLink = RecipeTool.builder().id(UUID.randomUUID()).recipe(recipe).tool(whisk).quantity(BigDecimal.ONE).build();
        step1 = RecipeStep.builder().id(UUID.randomUUID()).recipe(recipe).stepNumber(1).build();
        step2 = RecipeStep.builder().id(UUID.randomUUID()).recipe(recipe).stepNumber(2).build();
        when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.of(recipe));
        when(recipeRepository.findById(recipe2.getId())).thenReturn(Optional.of(recipe2));
        when(ingredientRepository.findById(flour.getId())).thenReturn(Optional.of(flour));
        when(ingredientRepository.findById(sugar.getId())).thenReturn(Optional.of(sugar));
        when(toolRepository.findById(bowl.getId())).thenReturn(Optional.of(bowl));
        when(toolRepository.findById(whisk.getId())).thenReturn(Optional.of(whisk));
        when(unitRepository.findById(gram.getId())).thenReturn(Optional.of(gram));
        for (RecipeIngredient link : List.of(flourLink, sugarLink)) {
            when(recipeIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        }
        for (RecipeTool link : List.of(bowlLink, whiskLink)) {
            when(recipeToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        }
        when(stepRepository.findById(step1.getId())).thenReturn(Optional.of(step1));
        when(stepRepository.findById(step2.getId())).thenReturn(Optional.of(step2));
        when(recipeIngredientRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(recipeToolRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stepIngredientRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stepToolRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    @Test
    void recipeChildRows_personalRecipe_shouldThrowAccessDenied() {
        recipe.setRecipeStatus(RecipeStatus.PERSONAL);
        assertCode(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                BigDecimal.ONE, null, null)), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertCode(() -> ingredientService.delete(flourLink.getId()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertCode(() -> toolService.delete(bowlLink.getId()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(step1.getId(), flourLink.getId(),
                BigDecimal.ONE, null)), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(step1.getId(), bowlLink.getId(),
                BigDecimal.ONE, null)), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        verify(recipeIngredientRepository, never()).save(any());
        verify(recipeIngredientRepository, never()).delete(any());
    }

    @Test
    void readRecipeChildRows_customerOrGuest_shouldSeeOnlyPublishedRecipes() {
        RecipeStepIngredient stepFlour = RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(step1)
                .recipeIngredient(flourLink).quantity(BigDecimal.ONE).build();
        RecipeStepTool stepBowl = RecipeStepTool.builder().id(UUID.randomUUID()).recipeStep(step1)
                .recipeTool(bowlLink).quantity(BigDecimal.ONE).build();
        when(stepIngredientRepository.findById(stepFlour.getId())).thenReturn(Optional.of(stepFlour));
        when(stepToolRepository.findById(stepBowl.getId())).thenReturn(Optional.of(stepBowl));
        UUID missingRecipe = UUID.randomUUID();

        for (Runnable asCaller : List.<Runnable>of(() -> TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER"), TestAuth::anonymous)) {
            asCaller.run();
            for (RecipeStatus status : List.of(RecipeStatus.DRAFT, RecipeStatus.HIDDEN, RecipeStatus.PERSONAL)) {
                recipe.setRecipeStatus(status);
                assertCode(() -> ingredientService.getByRecipe(recipe.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> ingredientService.getById(flourLink.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> toolService.getByRecipe(recipe.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> toolService.getById(bowlLink.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> stepIngredientService.getByRecipeStep(step1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> stepIngredientService.getById(stepFlour.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> stepToolService.getByRecipeStep(step1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
                assertCode(() -> stepToolService.getById(stepBowl.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
            }
            assertCode(() -> ingredientService.getByRecipe(missingRecipe), RecipeErrorCode.RECIPE_NOT_PUBLISHED);

            recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
            when(recipeIngredientRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(flourLink));
            assertThat(ingredientService.getByRecipe(recipe.getId())).hasSize(1);
            assertThat(toolService.getById(bowlLink.getId())).isNotNull();
            assertThat(stepIngredientService.getById(stepFlour.getId())).isNotNull();
            assertThat(stepToolService.getByRecipeStep(step1.getId())).isEmpty();
        }
    }

    @Test
    void getAllRecipeChildRows_eachRole_shouldFilterByRecipeStatus() {
        when(recipeIngredientRepository.findAll()).thenReturn(List.of(flourLink, sugarLink));
        when(recipeIngredientRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(flourLink));
        when(recipeToolRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        when(stepIngredientRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        when(stepToolRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());

        assertThat(ingredientService.getAll()).hasSize(2);

        TestAuth.anonymous();
        assertThat(ingredientService.getAll()).hasSize(1);
        assertThat(toolService.getAll()).isEmpty();
        assertThat(stepIngredientService.getAll()).isEmpty();
        assertThat(stepToolService.getAll()).isEmpty();
        verify(recipeToolRepository, never()).findAll();
        verify(stepIngredientRepository, never()).findAll();
        verify(stepToolRepository, never()).findAll();
    }

    @Test
    void readRecipeChildRows_staff_shouldSeeEveryStatus() {
        for (String role : List.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_BAKER_STAFF")) {
            TestAuth.login(UUID.randomUUID(), role);
            for (RecipeStatus status : RecipeStatus.values()) {
                recipe.setRecipeStatus(status);
                assertThat(ingredientService.getById(flourLink.getId())).isNotNull();
                assertThat(toolService.getByRecipe(recipe.getId())).isEmpty();
                assertThat(stepIngredientService.getByRecipeStep(step1.getId())).isEmpty();
            }
        }
    }

    @Test
    void deleteRecipeIngredient_managerOnPublishedRecipe_shouldBeAllowed() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        ingredientService.delete(sugarLink.getId());
        verify(recipeIngredientRepository).delete(sugarLink);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private static void assertBadRequest(ThrowingCallable call, String reason) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(400);
                    assertThat(((ResponseStatusException) e).getReason()).isEqualTo(reason);
                });
    }

    private void flourUsedBySteps(String... quantities) {
        when(stepIngredientRepository.existsByRecipeIngredient_Id(flourLink.getId())).thenReturn(true);
        when(stepIngredientRepository.findByRecipeIngredient_Id(flourLink.getId())).thenReturn(
                java.util.Arrays.stream(quantities).map(q -> RecipeStepIngredient.builder().id(UUID.randomUUID())
                        .recipeStep(step1).recipeIngredient(flourLink).quantity(new BigDecimal(q)).build()).toList());
    }

    private void bowlUsedBySteps(String... quantities) {
        when(stepToolRepository.existsByRecipeTool_Id(bowlLink.getId())).thenReturn(true);
        when(stepToolRepository.findByRecipeTool_Id(bowlLink.getId())).thenReturn(
                java.util.Arrays.stream(quantities).map(q -> RecipeStepTool.builder().id(UUID.randomUUID())
                        .recipeStep(step1).recipeTool(bowlLink).quantity(new BigDecimal(q)).build()).toList());
    }

    // UTCID01
    @Test
    void getRecipeIngredientById_existingRow_shouldReturnNameQuantityAndUnit() {
        RecipeIngredientResponse response = ingredientService.getById(flourLink.getId());
        assertThat(response.getIngredientName()).isEqualTo("Flour");
        assertThat(response.getQuantity()).isEqualByComparingTo("200");
        assertThat(response.getUnitName()).isEqualTo("g");
    }

    // UTCID02
    @Test
    void getRecipeIngredientById_unknownId_shouldThrowNotFound() {
        assertThatThrownBy(() -> ingredientService.getById(UUID.randomUUID())).hasMessage("RecipeIngredient not found");
    }

    // UTCID01
    @Test
    void createRecipeIngredient_withUnitAndNote_shouldCreateRow() {
        RecipeIngredientResponse response = ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), "rây trước"));
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getIngredientName()).isEqualTo("Flour");
        assertThat(response.getNote()).isEqualTo("rây trước");
    }

    // UTCID02
    @Test
    void createRecipeIngredient_withoutNote_shouldCreateRow() {
        RecipeIngredientResponse response = ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null));
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getIngredientName()).isEqualTo("Flour");
    }

    // UTCID03
    @Test
    void createRecipeIngredient_withoutUnit_shouldCreateRowWithoutUnit() {
        RecipeIngredientResponse response = ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), null, null));
        assertThat(response.getUnitId()).isNull();
        assertThat(response.getUnitName()).isNull();
    }

    // UTCID09
    @Test
    void createRecipeIngredient_unpublishedIngredient_shouldThrowNotPublished() {
        flour.setStatus(CatalogStatus.AI_GENERATED);
        assertCode(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null)), RecipeCatalogErrorCode.NOT_PUBLISHED);
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID10
    @Test
    void createRecipeIngredient_unpublishedUnit_shouldThrowNotPublished() {
        gram.setStatus(CatalogStatus.AI_GENERATED);
        assertCode(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null)), RecipeCatalogErrorCode.NOT_PUBLISHED);
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void createRecipeIngredient_ingredientAlreadyInRecipe_shouldThrowAlreadyExists() {
        when(recipeIngredientRepository.existsByRecipe_IdAndIngredient_Id(recipe.getId(), flour.getId())).thenReturn(true);
        assertBadRequest(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null)), "Ingredient already exists in recipe");
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void createRecipeIngredient_unknownRecipe_shouldThrowRecipeNotFound() {
        assertThatThrownBy(() -> ingredientService.create(new RecipeIngredientRequest(UUID.randomUUID(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null))).hasMessage("Recipe not found");
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void createRecipeIngredient_unknownIngredient_shouldThrowIngredientNotFound() {
        assertThatThrownBy(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), UUID.randomUUID(),
                new BigDecimal("200"), gram.getId(), null))).hasMessage("Ingredient not found");
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID01
    @Test
    void updateRecipeIngredient_quantityAboveStepUsage_shouldUpdateQuantity() {
        flourUsedBySteps("150");
        RecipeIngredientResponse response = ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("250"), gram.getId(), null));
        assertThat(response.getQuantity()).isEqualByComparingTo("250");
    }

    // UTCID02
    @Test
    void updateRecipeIngredient_newNote_shouldUpdateNote() {
        flourUsedBySteps("150");
        RecipeIngredientResponse response = ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("200"), gram.getId(), "ghi chú mới"));
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getNote()).isEqualTo("ghi chú mới");
    }

    // UTCID03
    @Test
    void updateRecipeIngredient_quantityEqualToStepUsage_shouldUpdateQuantity() {
        flourUsedBySteps("150");
        RecipeIngredientResponse response = ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("150"), gram.getId(), null));
        assertThat(response.getQuantity()).isEqualByComparingTo("150");
    }

    // UTCID04
    @Test
    void updateRecipeIngredient_unusedRowToAnotherRecipe_shouldMoveRow() {
        RecipeIngredientResponse response = ingredientService.update(sugarLink.getId(), new RecipeIngredientRequest(recipe2.getId(),
                sugar.getId(), new BigDecimal("50"), gram.getId(), null));
        assertThat(response.getRecipeId()).isEqualTo(recipe2.getId());
    }

    // UTCID05
    @Test
    void updateRecipeIngredient_rowUsedByStepsToAnotherRecipe_shouldThrowUsedBySteps() {
        flourUsedBySteps("150");
        assertCode(() -> ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe2.getId(),
                flour.getId(), new BigDecimal("200"), gram.getId(), null)), RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void updateRecipeIngredient_ingredientAlreadyInRecipe_shouldThrowAlreadyExists() {
        when(recipeIngredientRepository.existsByRecipe_IdAndIngredient_Id(recipe.getId(), flour.getId())).thenReturn(true);
        assertBadRequest(() -> ingredientService.update(sugarLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("50"), gram.getId(), null)), "Ingredient already exists in recipe");
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void updateRecipeIngredient_quantityBelowStepUsage_shouldThrowBelowStepUsage() {
        flourUsedBySteps("150");
        assertCode(() -> ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("100"), gram.getId(), null)), RecipeErrorCode.RECIPE_QUANTITY_BELOW_STEP_USAGE);
        verify(recipeIngredientRepository, never()).save(any());
    }

    // UTCID08
    @Test
    void updateRecipeIngredient_unknownId_shouldThrowNotFound() {
        assertThatThrownBy(() -> ingredientService.update(UUID.randomUUID(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("100"), gram.getId(), null))).hasMessage("RecipeIngredient not found");
    }

    // UTCID01
    @Test
    void deleteRecipeIngredient_unusedRow_shouldDeleteIt() {
        ingredientService.delete(sugarLink.getId());
        verify(recipeIngredientRepository).delete(sugarLink);
    }

    // UTCID02
    @Test
    void deleteRecipeIngredient_rowUsedBySteps_shouldThrowUsedBySteps() {
        flourUsedBySteps("150");
        assertCode(() -> ingredientService.delete(flourLink.getId()), RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeIngredientRepository, never()).delete(any());
    }

    // UTCID03
    @Test
    void deleteRecipeIngredient_unknownId_shouldThrowNotFound() {
        assertThatThrownBy(() -> ingredientService.delete(UUID.randomUUID())).hasMessage("RecipeIngredient not found");
        verify(recipeIngredientRepository, never()).delete(any());
    }

    // UTCID01
    @Test
    void getRecipeToolById_existingRow_shouldReturnNameAndQuantity() {
        RecipeToolResponse response = toolService.getById(bowlLink.getId());
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getQuantity()).isEqualByComparingTo("2");
    }

    // UTCID02
    @Test
    void getRecipeToolById_unknownId_shouldThrowNotFound() {
        assertThatThrownBy(() -> toolService.getById(UUID.randomUUID())).hasMessage("RecipeTool not found");
    }

    // UTCID01
    @Test
    void createRecipeTool_withNote_shouldCreateRow() {
        RecipeToolResponse response = toolService.create(new RecipeToolRequest(recipe.getId(), bowl.getId(), new BigDecimal("2"), "tô lớn"));
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getNote()).isEqualTo("tô lớn");
    }

    // UTCID02
    @Test
    void createRecipeTool_withoutNote_shouldCreateRow() {
        RecipeToolResponse response = toolService.create(new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null));
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getNote()).isNull();
    }

    // UTCID03
    @Test
    void createRecipeTool_toolAlreadyInRecipe_shouldThrowAlreadyExists() {
        when(recipeToolRepository.existsByRecipe_IdAndTool_Id(recipe.getId(), bowl.getId())).thenReturn(true);
        assertBadRequest(() -> toolService.create(new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)),
                "Tool already exists in recipe");
        verify(recipeToolRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void createRecipeTool_unknownRecipe_shouldThrowRecipeNotFound() {
        assertThatThrownBy(() -> toolService.create(new RecipeToolRequest(UUID.randomUUID(), bowl.getId(), BigDecimal.ONE, null)))
                .hasMessage("Recipe not found");
        verify(recipeToolRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void createRecipeTool_unknownTool_shouldThrowToolNotFound() {
        assertThatThrownBy(() -> toolService.create(new RecipeToolRequest(recipe.getId(), UUID.randomUUID(), BigDecimal.ONE, null)))
                .hasMessage("Tool not found");
        verify(recipeToolRepository, never()).save(any());
    }

    // UTCID01
    @Test
    void updateRecipeTool_quantityAboveStepUsage_shouldUpdateQuantity() {
        bowlUsedBySteps("2", "1");
        assertThat(toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), new BigDecimal("3"), null))
                .getQuantity()).isEqualByComparingTo("3");
    }

    // UTCID02
    @Test
    void updateRecipeTool_quantityEqualToStepUsage_shouldUpdateQuantity() {
        bowlUsedBySteps("2", "1");
        assertThat(toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), new BigDecimal("2"), null))
                .getQuantity()).isEqualByComparingTo("2");
    }

    // UTCID03
    @Test
    void updateRecipeTool_unusedRowToAnotherRecipe_shouldMoveRow() {
        assertThat(toolService.update(whiskLink.getId(), new RecipeToolRequest(recipe2.getId(), whisk.getId(), BigDecimal.ONE, null))
                .getRecipeId()).isEqualTo(recipe2.getId());
    }

    // UTCID04
    @Test
    void updateRecipeTool_rowUsedByStepsToAnotherRecipe_shouldThrowUsedBySteps() {
        bowlUsedBySteps("2");
        assertCode(() -> toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe2.getId(), bowl.getId(), new BigDecimal("2"), null)),
                RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeToolRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void updateRecipeTool_toolAlreadyInRecipe_shouldThrowAlreadyExists() {
        when(recipeToolRepository.existsByRecipe_IdAndTool_Id(recipe.getId(), bowl.getId())).thenReturn(true);
        assertBadRequest(() -> toolService.update(whiskLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)),
                "Tool already exists in recipe");
        verify(recipeToolRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void updateRecipeTool_quantityBelowStepUsage_shouldThrowBelowStepUsage() {
        bowlUsedBySteps("2", "1");
        assertCode(() -> toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_QUANTITY_BELOW_STEP_USAGE);
        verify(recipeToolRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void updateRecipeTool_unknownId_shouldThrowNotFound() {
        assertThatThrownBy(() -> toolService.update(UUID.randomUUID(), new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)))
                .hasMessage("RecipeTool not found");
    }

    // UTCID01
    @Test
    void deleteRecipeTool_unusedRow_shouldDeleteIt() {
        toolService.delete(whiskLink.getId());
        verify(recipeToolRepository).delete(whiskLink);
    }

    // UTCID02
    @Test
    void deleteRecipeTool_rowUsedBySteps_shouldThrowUsedBySteps() {
        bowlUsedBySteps("1");
        assertCode(() -> toolService.delete(bowlLink.getId()), RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeToolRepository, never()).delete(any());
    }

    // UTCID03
    @Test
    void deleteRecipeTool_unknownId_shouldThrowNotFound() {
        assertThatThrownBy(() -> toolService.delete(UUID.randomUUID())).hasMessage("RecipeTool not found");
        verify(recipeToolRepository, never()).delete(any());
    }

    private RecipeStepIngredient l1;
    private RecipeStepIngredient l2;

    private void flourStepLinks(boolean withStep2) {
        l1 = RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(step1).recipeIngredient(flourLink)
                .quantity(new BigDecimal("150")).build();
        l2 = RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(step2).recipeIngredient(flourLink)
                .quantity(new BigDecimal("50")).build();
        when(stepIngredientRepository.findByRecipeIngredient_Id(flourLink.getId())).thenReturn(withStep2 ? List.of(l1, l2) : List.of(l1));
        when(stepIngredientRepository.findById(l1.getId())).thenReturn(Optional.of(l1));
    }

    private RecipeStepIngredientRequest stepFlour(RecipeStep step, String qty, String note) {
        return new RecipeStepIngredientRequest(step.getId(), flourLink.getId(), new BigDecimal(qty), note);
    }

    // UTCID01
    @Test
    void createStepIngredient_noteWithSpaces_shouldTrimNote() {
        flourStepLinks(false);
        RecipeStepIngredientResponse response = stepIngredientService.create(stepFlour(step2, "30", "  thêm từ từ "));
        assertThat(response.getNote()).isEqualTo("thêm từ từ");
        assertThat(response.getQuantity()).isEqualByComparingTo("30");
    }

    // UTCID02
    @Test
    void createStepIngredient_exactlyRemainingQuantity_shouldBeAccepted() {
        flourStepLinks(false);
        assertThat(stepIngredientService.create(stepFlour(step2, "50", null)).getQuantity()).isEqualByComparingTo("50");
    }

    // UTCID03
    @Test
    void createStepIngredient_blankNote_shouldStoreNull() {
        flourStepLinks(false);
        assertThat(stepIngredientService.create(stepFlour(step2, "10", "   ")).getNote()).isNull();
    }

    // UTCID04
    @Test
    void createStepIngredient_unknownStep_shouldThrowStepNotFound() {
        flourStepLinks(false);
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(UUID.randomUUID(), flourLink.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_STEP_NOT_FOUND);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void createStepIngredient_unknownRecipeIngredient_shouldThrowRecipeIngredientNotFound() {
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(step2.getId(), UUID.randomUUID(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_INGREDIENT_NOT_FOUND);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void createStepIngredient_ingredientOfAnotherRecipe_shouldThrowItemNotInRecipe() {
        RecipeIngredient foreign = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(recipe2).ingredient(flour).quantity(BigDecimal.TEN).build();
        when(recipeIngredientRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(step2.getId(), foreign.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void createStepIngredient_ingredientAlreadyInStep_shouldThrowDuplicate() {
        flourStepLinks(false);
        assertCode(() -> stepIngredientService.create(stepFlour(step1, "10", null)), RecipeErrorCode.STEP_INGREDIENT_DUPLICATE);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID08
    @Test
    void createStepIngredient_aboveRemainingQuantity_shouldThrowQuantityExceedsRecipe() {
        flourStepLinks(false);
        assertCode(() -> stepIngredientService.create(stepFlour(step2, "60", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID01
    @Test
    void updateStepIngredient_lowerQuantity_shouldUpdateIt() {
        flourStepLinks(true);
        assertThat(stepIngredientService.update(l1.getId(), stepFlour(step1, "100", null)).getQuantity()).isEqualByComparingTo("100");
    }

    // UTCID02
    @Test
    void updateStepIngredient_exactlyAvailableQuantity_shouldBeAccepted() {
        flourStepLinks(true);
        assertThat(stepIngredientService.update(l1.getId(), stepFlour(step1, "150", null)).getQuantity()).isEqualByComparingTo("150");
    }

    // UTCID03
    @Test
    void updateStepIngredient_aboveAvailableQuantity_shouldThrowQuantityExceedsRecipe() {
        flourStepLinks(true);
        assertCode(() -> stepIngredientService.update(l1.getId(), stepFlour(step1, "160", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void updateStepIngredient_moveToStepAlreadyUsingIt_shouldThrowDuplicate() {
        flourStepLinks(true);
        assertCode(() -> stepIngredientService.update(l1.getId(), stepFlour(step2, "10", null)), RecipeErrorCode.STEP_INGREDIENT_DUPLICATE);
        verify(stepIngredientRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void updateStepIngredient_unknownId_shouldThrowNotFound() {
        assertCode(() -> stepIngredientService.update(UUID.randomUUID(), stepFlour(step1, "10", null)),
                RecipeErrorCode.RECIPE_STEP_INGREDIENT_NOT_FOUND);
    }

    // UTCID01
    @Test
    void deleteStepIngredient_existingRow_shouldDeleteIt() {
        flourStepLinks(false);
        stepIngredientService.delete(l1.getId());
        verify(stepIngredientRepository).delete(l1);
    }

    // UTCID02
    @Test
    void deleteStepIngredient_unknownId_shouldThrowNotFound() {
        assertCode(() -> stepIngredientService.delete(UUID.randomUUID()), RecipeErrorCode.RECIPE_STEP_INGREDIENT_NOT_FOUND);
    }

    private RecipeStepTool t1;
    private RecipeStepTool t2;

    private void bowlStepLinks(boolean withStep2) {
        t1 = RecipeStepTool.builder().id(UUID.randomUUID()).recipeStep(step1).recipeTool(bowlLink).quantity(BigDecimal.ONE).build();
        t2 = RecipeStepTool.builder().id(UUID.randomUUID()).recipeStep(step2).recipeTool(bowlLink).quantity(BigDecimal.ONE).build();
        when(stepToolRepository.findByRecipeTool_Id(bowlLink.getId())).thenReturn(withStep2 ? List.of(t1, t2) : List.of(t1));
        when(stepToolRepository.findById(t1.getId())).thenReturn(Optional.of(t1));
    }

    private RecipeStepToolRequest stepBowl(RecipeStep step, String qty, String note) {
        return new RecipeStepToolRequest(step.getId(), bowlLink.getId(), new BigDecimal(qty), note);
    }

    // UTCID01
    @Test
    void createStepTool_noteWithSpaces_shouldTrimNote() {
        bowlStepLinks(false);
        RecipeStepToolResponse response = stepToolService.create(stepBowl(step2, "1", " to "));
        assertThat(response.getNote()).isEqualTo("to");
    }

    // UTCID02
    @Test
    void createStepTool_exactlyRecipeQuantity_shouldBeAccepted() {
        bowlStepLinks(false);
        assertThat(stepToolService.create(stepBowl(step2, "2", null)).getQuantity()).isEqualByComparingTo("2");
    }

    // UTCID03
    @Test
    void createStepTool_aboveRecipeQuantity_shouldThrowQuantityExceedsRecipe() {
        bowlStepLinks(false);
        assertCode(() -> stepToolService.create(stepBowl(step2, "3", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void createStepTool_toolAlreadyInStep_shouldThrowDuplicate() {
        bowlStepLinks(false);
        assertCode(() -> stepToolService.create(stepBowl(step1, "1", null)), RecipeErrorCode.STEP_TOOL_DUPLICATE);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void createStepTool_toolOfAnotherRecipe_shouldThrowItemNotInRecipe() {
        RecipeTool foreign = RecipeTool.builder().id(UUID.randomUUID()).recipe(recipe2).tool(bowl).quantity(BigDecimal.TEN).build();
        when(recipeToolRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(step2.getId(), foreign.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void createStepTool_unknownStep_shouldThrowStepNotFound() {
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(UUID.randomUUID(), bowlLink.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_STEP_NOT_FOUND);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void createStepTool_unknownRecipeTool_shouldThrowRecipeToolNotFound() {
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(step2.getId(), UUID.randomUUID(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_TOOL_NOT_FOUND);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID01
    @Test
    void updateStepTool_newNote_shouldUpdateNote() {
        bowlStepLinks(true);
        assertThat(stepToolService.update(t1.getId(), stepBowl(step1, "1", "ghi chú")).getNote()).isEqualTo("ghi chú");
    }

    // UTCID02
    @Test
    void updateStepTool_exactlyRecipeQuantity_shouldBeAccepted() {
        bowlStepLinks(true);
        assertThat(stepToolService.update(t1.getId(), stepBowl(step1, "2", null)).getQuantity()).isEqualByComparingTo("2");
    }

    // UTCID03
    @Test
    void updateStepTool_aboveRecipeQuantity_shouldThrowQuantityExceedsRecipe() {
        bowlStepLinks(true);
        assertCode(() -> stepToolService.update(t1.getId(), stepBowl(step1, "3", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void updateStepTool_moveToStepAlreadyUsingIt_shouldThrowDuplicate() {
        bowlStepLinks(true);
        assertCode(() -> stepToolService.update(t1.getId(), stepBowl(step2, "1", null)), RecipeErrorCode.STEP_TOOL_DUPLICATE);
        verify(stepToolRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void updateStepTool_unknownId_shouldThrowNotFound() {
        assertCode(() -> stepToolService.update(UUID.randomUUID(), stepBowl(step1, "1", null)), RecipeErrorCode.RECIPE_STEP_TOOL_NOT_FOUND);
    }

    // UTCID01
    @Test
    void deleteStepTool_existingRow_shouldDeleteIt() {
        bowlStepLinks(false);
        stepToolService.delete(t1.getId());
        verify(stepToolRepository).delete(t1);
    }

    // UTCID02
    @Test
    void deleteStepTool_unknownId_shouldThrowNotFound() {
        assertCode(() -> stepToolService.delete(UUID.randomUUID()), RecipeErrorCode.RECIPE_STEP_TOOL_NOT_FOUND);
    }

    // ---- list / read methods ----

    private RecipeStepTool stepBowl(RecipeStep step) {
        return RecipeStepTool.builder().id(UUID.randomUUID()).recipeStep(step).recipeTool(bowlLink).quantity(BigDecimal.ONE).build();
    }

    private RecipeStepIngredient stepFlour(RecipeStep step) {
        return RecipeStepIngredient.builder().id(UUID.randomUUID()).recipeStep(step).recipeIngredient(flourLink)
                .quantity(new BigDecimal("100")).build();
    }

    private void asCustomer() {
        TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER");
    }

    // UTCID01
    @Test
    void getAllRecipeTools_staff_shouldReturnEveryRow() {
        when(recipeToolRepository.findAll()).thenReturn(List.of(bowlLink, whiskLink));
        assertThat(toolService.getAll()).extracting(RecipeToolResponse::getToolName).containsExactly("Bowl", "Whisk");
        verify(recipeToolRepository, never()).findByRecipe_RecipeStatus(any());
    }

    // UTCID02
    @Test
    void getAllRecipeTools_customer_shouldReturnOnlyPublishedRecipes() {
        asCustomer();
        when(recipeToolRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(bowlLink));
        assertThat(toolService.getAll()).hasSize(1);
        verify(recipeToolRepository, never()).findAll();
    }

    // UTCID03
    @Test
    void getAllRecipeTools_customerWithoutPublishedRows_shouldReturnEmptyList() {
        asCustomer();
        when(recipeToolRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(toolService.getAll()).isEmpty();
    }

    // UTCID01
    @Test
    void getRecipeToolsByRecipe_staff_shouldReturnRowsOfRecipe() {
        when(recipeToolRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(bowlLink, whiskLink));
        assertThat(toolService.getByRecipe(recipe.getId())).hasSize(2)
                .allSatisfy(t -> assertThat(t.getRecipeId()).isEqualTo(recipe.getId()));
    }

    // UTCID02
    @Test
    void getRecipeToolsByRecipe_customerOnPublishedRecipe_shouldReturnRows() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(recipeToolRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(bowlLink));
        assertThat(toolService.getByRecipe(recipe.getId())).hasSize(1);
    }

    // UTCID03
    @Test
    void getRecipeToolsByRecipe_customerOnDraftRecipe_shouldThrowNotPublished() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> toolService.getByRecipe(recipe.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(recipeToolRepository, never()).findByRecipe_Id(any());
    }

    // UTCID04
    @Test
    void getRecipeToolsByRecipe_customerOnUnknownRecipe_shouldThrowNotPublished() {
        asCustomer();
        assertCode(() -> toolService.getByRecipe(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    // UTCID05
    @Test
    void getRecipeToolsByRecipe_recipeWithoutTools_shouldReturnEmptyList() {
        when(recipeToolRepository.findByRecipe_Id(recipe2.getId())).thenReturn(List.of());
        assertThat(toolService.getByRecipe(recipe2.getId())).isEmpty();
    }

    // UTCID01
    @Test
    void getAllRecipeIngredients_staff_shouldReturnEveryRow() {
        when(recipeIngredientRepository.findAll()).thenReturn(List.of(flourLink, sugarLink));
        assertThat(ingredientService.getAll()).extracting(RecipeIngredientResponse::getIngredientName)
                .containsExactly("Flour", "Sugar");
        verify(recipeIngredientRepository, never()).findByRecipe_RecipeStatus(any());
    }

    // UTCID02
    @Test
    void getAllRecipeIngredients_customer_shouldReturnOnlyPublishedRecipes() {
        asCustomer();
        when(recipeIngredientRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(flourLink));
        assertThat(ingredientService.getAll()).hasSize(1);
        verify(recipeIngredientRepository, never()).findAll();
    }

    // UTCID03
    @Test
    void getAllRecipeIngredients_customerWithoutPublishedRows_shouldReturnEmptyList() {
        asCustomer();
        when(recipeIngredientRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(ingredientService.getAll()).isEmpty();
    }

    // UTCID01
    @Test
    void getRecipeIngredientsByRecipe_staff_shouldReturnRowsOfRecipe() {
        when(recipeIngredientRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(flourLink, sugarLink));
        assertThat(ingredientService.getByRecipe(recipe.getId())).hasSize(2)
                .allSatisfy(i -> assertThat(i.getRecipeId()).isEqualTo(recipe.getId()));
    }

    // UTCID02
    @Test
    void getRecipeIngredientsByRecipe_customerOnPublishedRecipe_shouldReturnRows() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(recipeIngredientRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(flourLink));
        assertThat(ingredientService.getByRecipe(recipe.getId())).hasSize(1);
    }

    // UTCID03
    @Test
    void getRecipeIngredientsByRecipe_customerOnDraftRecipe_shouldThrowNotPublished() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> ingredientService.getByRecipe(recipe.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(recipeIngredientRepository, never()).findByRecipe_Id(any());
    }

    // UTCID04
    @Test
    void getRecipeIngredientsByRecipe_customerOnUnknownRecipe_shouldThrowNotPublished() {
        asCustomer();
        assertCode(() -> ingredientService.getByRecipe(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    // UTCID05
    @Test
    void getRecipeIngredientsByRecipe_recipeWithoutIngredients_shouldReturnEmptyList() {
        when(recipeIngredientRepository.findByRecipe_Id(recipe2.getId())).thenReturn(List.of());
        assertThat(ingredientService.getByRecipe(recipe2.getId())).isEmpty();
    }

    // UTCID01
    @Test
    void getAllStepTools_staff_shouldReturnEveryRow() {
        when(stepToolRepository.findAll()).thenReturn(List.of(stepBowl(step1), stepBowl(step2)));
        assertThat(stepToolService.getAll()).hasSize(2);
        verify(stepToolRepository, never()).findByRecipeStep_Recipe_RecipeStatus(any());
    }

    // UTCID02
    @Test
    void getAllStepTools_customer_shouldReturnOnlyPublishedRecipes() {
        asCustomer();
        when(stepToolRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(stepBowl(step1)));
        assertThat(stepToolService.getAll()).hasSize(1);
        verify(stepToolRepository, never()).findAll();
    }

    // UTCID03
    @Test
    void getAllStepTools_customerWithoutPublishedRows_shouldReturnEmptyList() {
        asCustomer();
        when(stepToolRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(stepToolService.getAll()).isEmpty();
    }

    // UTCID01
    @Test
    void getStepToolById_staff_shouldReturnToolStepAndQuantity() {
        RecipeStepTool link = stepBowl(step1);
        when(stepToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        RecipeStepToolResponse response = stepToolService.getById(link.getId());
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getRecipeStepId()).isEqualTo(step1.getId());
        assertThat(response.getQuantity()).isEqualByComparingTo("1");
    }

    // UTCID02
    @Test
    void getStepToolById_unknownId_shouldThrowNotFound() {
        assertCode(() -> stepToolService.getById(UUID.randomUUID()), RecipeErrorCode.RECIPE_STEP_TOOL_NOT_FOUND);
    }

    // UTCID03
    @Test
    void getStepToolById_customerOnPublishedRecipe_shouldReturnRow() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        RecipeStepTool link = stepBowl(step1);
        when(stepToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertThat(stepToolService.getById(link.getId()).getToolName()).isEqualTo("Bowl");
    }

    // UTCID04
    @Test
    void getStepToolById_customerOnDraftRecipe_shouldThrowNotPublished() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        RecipeStepTool link = stepBowl(step1);
        when(stepToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertCode(() -> stepToolService.getById(link.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    // UTCID01
    @Test
    void getStepToolsByStep_staff_shouldReturnRowsOfStep() {
        when(stepToolRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepBowl(step1)));
        assertThat(stepToolService.getByRecipeStep(step1.getId())).hasSize(1)
                .allSatisfy(t -> assertThat(t.getRecipeStepId()).isEqualTo(step1.getId()));
    }

    // UTCID02
    @Test
    void getStepToolsByStep_customerOnPublishedRecipe_shouldReturnRows() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(stepToolRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepBowl(step1)));
        assertThat(stepToolService.getByRecipeStep(step1.getId())).hasSize(1);
    }

    // UTCID03
    @Test
    void getStepToolsByStep_customerOnDraftRecipe_shouldThrowNotPublished() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> stepToolService.getByRecipeStep(step1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(stepToolRepository, never()).findByRecipeStep_Id(any());
    }

    // UTCID04
    @Test
    void getStepToolsByStep_customerOnUnknownStep_shouldThrowNotPublished() {
        asCustomer();
        assertCode(() -> stepToolService.getByRecipeStep(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    // UTCID05
    @Test
    void getStepToolsByStep_stepWithoutTools_shouldReturnEmptyList() {
        when(stepToolRepository.findByRecipeStep_Id(step2.getId())).thenReturn(List.of());
        assertThat(stepToolService.getByRecipeStep(step2.getId())).isEmpty();
    }

    // UTCID01
    @Test
    void getAllStepIngredients_staff_shouldReturnEveryRow() {
        when(stepIngredientRepository.findAll()).thenReturn(List.of(stepFlour(step1), stepFlour(step2)));
        assertThat(stepIngredientService.getAll()).hasSize(2);
        verify(stepIngredientRepository, never()).findByRecipeStep_Recipe_RecipeStatus(any());
    }

    // UTCID02
    @Test
    void getAllStepIngredients_customer_shouldReturnOnlyPublishedRecipes() {
        asCustomer();
        when(stepIngredientRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(stepFlour(step1)));
        assertThat(stepIngredientService.getAll()).hasSize(1);
        verify(stepIngredientRepository, never()).findAll();
    }

    // UTCID03
    @Test
    void getAllStepIngredients_customerWithoutPublishedRows_shouldReturnEmptyList() {
        asCustomer();
        when(stepIngredientRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(stepIngredientService.getAll()).isEmpty();
    }

    // UTCID01
    @Test
    void getStepIngredientById_staff_shouldReturnNameUnitAndQuantity() {
        RecipeStepIngredient link = stepFlour(step1);
        when(stepIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        RecipeStepIngredientResponse response = stepIngredientService.getById(link.getId());
        assertThat(response.getIngredientName()).isEqualTo("Flour");
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getQuantity()).isEqualByComparingTo("100");
    }

    // UTCID02
    @Test
    void getStepIngredientById_unknownId_shouldThrowNotFound() {
        assertCode(() -> stepIngredientService.getById(UUID.randomUUID()), RecipeErrorCode.RECIPE_STEP_INGREDIENT_NOT_FOUND);
    }

    // UTCID03
    @Test
    void getStepIngredientById_customerOnPublishedRecipe_shouldReturnRow() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        RecipeStepIngredient link = stepFlour(step1);
        when(stepIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertThat(stepIngredientService.getById(link.getId()).getIngredientName()).isEqualTo("Flour");
    }

    // UTCID04
    @Test
    void getStepIngredientById_customerOnDraftRecipe_shouldThrowNotPublished() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        RecipeStepIngredient link = stepFlour(step1);
        when(stepIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertCode(() -> stepIngredientService.getById(link.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    // UTCID01
    @Test
    void getStepIngredientsByStep_staff_shouldReturnRowsOfStep() {
        when(stepIngredientRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepFlour(step1)));
        assertThat(stepIngredientService.getByRecipeStep(step1.getId())).hasSize(1)
                .allSatisfy(i -> assertThat(i.getRecipeStepId()).isEqualTo(step1.getId()));
    }

    // UTCID02
    @Test
    void getStepIngredientsByStep_customerOnPublishedRecipe_shouldReturnRows() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(stepIngredientRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepFlour(step1)));
        assertThat(stepIngredientService.getByRecipeStep(step1.getId())).hasSize(1);
    }

    // UTCID03
    @Test
    void getStepIngredientsByStep_customerOnDraftRecipe_shouldThrowNotPublished() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> stepIngredientService.getByRecipeStep(step1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(stepIngredientRepository, never()).findByRecipeStep_Id(any());
    }

    // UTCID04
    @Test
    void getStepIngredientsByStep_customerOnUnknownStep_shouldThrowNotPublished() {
        asCustomer();
        assertCode(() -> stepIngredientService.getByRecipeStep(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    // UTCID05
    @Test
    void getStepIngredientsByStep_stepWithoutIngredients_shouldReturnEmptyList() {
        when(stepIngredientRepository.findByRecipeStep_Id(step2.getId())).thenReturn(List.of());
        assertThat(stepIngredientService.getByRecipeStep(step2.getId())).isEmpty();
    }
}
