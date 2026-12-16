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
    void ChildRows_PersonalRecipe_AreLocked() {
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
    void ReadChildRows_CustomerAndGuest_OnlyPublishedRecipes() {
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
    void ReadChildRows_GetAll_FiltersByRole() {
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
    void ReadChildRows_Staff_SeeEveryStatus() {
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
    void ChildRows_ManagerOnPublishedRecipe_IsAllowed() {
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

    @Test
    void GetRecipeIngredientById_UTCID01() {
        RecipeIngredientResponse response = ingredientService.getById(flourLink.getId());
        assertThat(response.getIngredientName()).isEqualTo("Flour");
        assertThat(response.getQuantity()).isEqualByComparingTo("200");
        assertThat(response.getUnitName()).isEqualTo("g");
    }

    @Test
    void GetRecipeIngredientById_UTCID02() {
        assertThatThrownBy(() -> ingredientService.getById(UUID.randomUUID())).hasMessage("RecipeIngredient not found");
    }

    @Test
    void CreateRecipeIngredient_UTCID01() {
        RecipeIngredientResponse response = ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), "rây trước"));
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getIngredientName()).isEqualTo("Flour");
        assertThat(response.getNote()).isEqualTo("rây trước");
    }

    @Test
    void CreateRecipeIngredient_UTCID02() {
        RecipeIngredientResponse response = ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null));
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getIngredientName()).isEqualTo("Flour");
    }

    @Test
    void CreateRecipeIngredient_UTCID03() {
        RecipeIngredientResponse response = ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), null, null));
        assertThat(response.getUnitId()).isNull();
        assertThat(response.getUnitName()).isNull();
    }

    @Test
    void CreateRecipeIngredient_UTCID09() {
        flour.setStatus(CatalogStatus.AI_GENERATED);
        assertCode(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null)), RecipeCatalogErrorCode.NOT_PUBLISHED);
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void CreateRecipeIngredient_UTCID10() {
        gram.setStatus(CatalogStatus.AI_GENERATED);
        assertCode(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null)), RecipeCatalogErrorCode.NOT_PUBLISHED);
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void CreateRecipeIngredient_UTCID04() {
        when(recipeIngredientRepository.existsByRecipe_IdAndIngredient_Id(recipe.getId(), flour.getId())).thenReturn(true);
        assertBadRequest(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null)), "Ingredient already exists in recipe");
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void CreateRecipeIngredient_UTCID05() {
        assertThatThrownBy(() -> ingredientService.create(new RecipeIngredientRequest(UUID.randomUUID(), flour.getId(),
                new BigDecimal("200"), gram.getId(), null))).hasMessage("Recipe not found");
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void CreateRecipeIngredient_UTCID06() {
        assertThatThrownBy(() -> ingredientService.create(new RecipeIngredientRequest(recipe.getId(), UUID.randomUUID(),
                new BigDecimal("200"), gram.getId(), null))).hasMessage("Ingredient not found");
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeIngredient_UTCID01() {
        flourUsedBySteps("150");
        RecipeIngredientResponse response = ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("250"), gram.getId(), null));
        assertThat(response.getQuantity()).isEqualByComparingTo("250");
    }

    @Test
    void UpdateRecipeIngredient_UTCID02() {
        flourUsedBySteps("150");
        RecipeIngredientResponse response = ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("200"), gram.getId(), "ghi chú mới"));
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getNote()).isEqualTo("ghi chú mới");
    }

    @Test
    void UpdateRecipeIngredient_UTCID03() {
        flourUsedBySteps("150");
        RecipeIngredientResponse response = ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("150"), gram.getId(), null));
        assertThat(response.getQuantity()).isEqualByComparingTo("150");
    }

    @Test
    void UpdateRecipeIngredient_UTCID04() {
        RecipeIngredientResponse response = ingredientService.update(sugarLink.getId(), new RecipeIngredientRequest(recipe2.getId(),
                sugar.getId(), new BigDecimal("50"), gram.getId(), null));
        assertThat(response.getRecipeId()).isEqualTo(recipe2.getId());
    }

    @Test
    void UpdateRecipeIngredient_UTCID05() {
        flourUsedBySteps("150");
        assertCode(() -> ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe2.getId(),
                flour.getId(), new BigDecimal("200"), gram.getId(), null)), RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeIngredient_UTCID06() {
        when(recipeIngredientRepository.existsByRecipe_IdAndIngredient_Id(recipe.getId(), flour.getId())).thenReturn(true);
        assertBadRequest(() -> ingredientService.update(sugarLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("50"), gram.getId(), null)), "Ingredient already exists in recipe");
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeIngredient_UTCID07() {
        flourUsedBySteps("150");
        assertCode(() -> ingredientService.update(flourLink.getId(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("100"), gram.getId(), null)), RecipeErrorCode.RECIPE_QUANTITY_BELOW_STEP_USAGE);
        verify(recipeIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeIngredient_UTCID08() {
        assertThatThrownBy(() -> ingredientService.update(UUID.randomUUID(), new RecipeIngredientRequest(recipe.getId(),
                flour.getId(), new BigDecimal("100"), gram.getId(), null))).hasMessage("RecipeIngredient not found");
    }

    @Test
    void DeleteRecipeIngredient_UTCID01() {
        ingredientService.delete(sugarLink.getId());
        verify(recipeIngredientRepository).delete(sugarLink);
    }

    @Test
    void DeleteRecipeIngredient_UTCID02() {
        flourUsedBySteps("150");
        assertCode(() -> ingredientService.delete(flourLink.getId()), RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeIngredientRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeIngredient_UTCID03() {
        assertThatThrownBy(() -> ingredientService.delete(UUID.randomUUID())).hasMessage("RecipeIngredient not found");
        verify(recipeIngredientRepository, never()).delete(any());
    }

    @Test
    void GetRecipeToolById_UTCID01() {
        RecipeToolResponse response = toolService.getById(bowlLink.getId());
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getQuantity()).isEqualByComparingTo("2");
    }

    @Test
    void GetRecipeToolById_UTCID02() {
        assertThatThrownBy(() -> toolService.getById(UUID.randomUUID())).hasMessage("RecipeTool not found");
    }

    @Test
    void CreateRecipeTool_UTCID01() {
        RecipeToolResponse response = toolService.create(new RecipeToolRequest(recipe.getId(), bowl.getId(), new BigDecimal("2"), "tô lớn"));
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getNote()).isEqualTo("tô lớn");
    }

    @Test
    void CreateRecipeTool_UTCID02() {
        RecipeToolResponse response = toolService.create(new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null));
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getNote()).isNull();
    }

    @Test
    void CreateRecipeTool_UTCID03() {
        when(recipeToolRepository.existsByRecipe_IdAndTool_Id(recipe.getId(), bowl.getId())).thenReturn(true);
        assertBadRequest(() -> toolService.create(new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)),
                "Tool already exists in recipe");
        verify(recipeToolRepository, never()).save(any());
    }

    @Test
    void CreateRecipeTool_UTCID04() {
        assertThatThrownBy(() -> toolService.create(new RecipeToolRequest(UUID.randomUUID(), bowl.getId(), BigDecimal.ONE, null)))
                .hasMessage("Recipe not found");
        verify(recipeToolRepository, never()).save(any());
    }

    @Test
    void CreateRecipeTool_UTCID05() {
        assertThatThrownBy(() -> toolService.create(new RecipeToolRequest(recipe.getId(), UUID.randomUUID(), BigDecimal.ONE, null)))
                .hasMessage("Tool not found");
        verify(recipeToolRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeTool_UTCID01() {
        bowlUsedBySteps("2", "1");
        assertThat(toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), new BigDecimal("3"), null))
                .getQuantity()).isEqualByComparingTo("3");
    }

    @Test
    void UpdateRecipeTool_UTCID02() {
        bowlUsedBySteps("2", "1");
        assertThat(toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), new BigDecimal("2"), null))
                .getQuantity()).isEqualByComparingTo("2");
    }

    @Test
    void UpdateRecipeTool_UTCID03() {
        assertThat(toolService.update(whiskLink.getId(), new RecipeToolRequest(recipe2.getId(), whisk.getId(), BigDecimal.ONE, null))
                .getRecipeId()).isEqualTo(recipe2.getId());
    }

    @Test
    void UpdateRecipeTool_UTCID04() {
        bowlUsedBySteps("2");
        assertCode(() -> toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe2.getId(), bowl.getId(), new BigDecimal("2"), null)),
                RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeToolRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeTool_UTCID05() {
        when(recipeToolRepository.existsByRecipe_IdAndTool_Id(recipe.getId(), bowl.getId())).thenReturn(true);
        assertBadRequest(() -> toolService.update(whiskLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)),
                "Tool already exists in recipe");
        verify(recipeToolRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeTool_UTCID06() {
        bowlUsedBySteps("2", "1");
        assertCode(() -> toolService.update(bowlLink.getId(), new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_QUANTITY_BELOW_STEP_USAGE);
        verify(recipeToolRepository, never()).save(any());
    }

    @Test
    void UpdateRecipeTool_UTCID07() {
        assertThatThrownBy(() -> toolService.update(UUID.randomUUID(), new RecipeToolRequest(recipe.getId(), bowl.getId(), BigDecimal.ONE, null)))
                .hasMessage("RecipeTool not found");
    }

    @Test
    void DeleteRecipeTool_UTCID01() {
        toolService.delete(whiskLink.getId());
        verify(recipeToolRepository).delete(whiskLink);
    }

    @Test
    void DeleteRecipeTool_UTCID02() {
        bowlUsedBySteps("1");
        assertCode(() -> toolService.delete(bowlLink.getId()), RecipeErrorCode.RECIPE_ITEM_USED_BY_STEPS);
        verify(recipeToolRepository, never()).delete(any());
    }

    @Test
    void DeleteRecipeTool_UTCID03() {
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

    @Test
    void CreateStepIngredient_UTCID01() {
        flourStepLinks(false);
        RecipeStepIngredientResponse response = stepIngredientService.create(stepFlour(step2, "30", "  thêm từ từ "));
        assertThat(response.getNote()).isEqualTo("thêm từ từ");
        assertThat(response.getQuantity()).isEqualByComparingTo("30");
    }

    @Test
    void CreateStepIngredient_UTCID02() {
        flourStepLinks(false);
        assertThat(stepIngredientService.create(stepFlour(step2, "50", null)).getQuantity()).isEqualByComparingTo("50");
    }

    @Test
    void CreateStepIngredient_UTCID03() {
        flourStepLinks(false);
        assertThat(stepIngredientService.create(stepFlour(step2, "10", "   ")).getNote()).isNull();
    }

    @Test
    void CreateStepIngredient_UTCID04() {
        flourStepLinks(false);
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(UUID.randomUUID(), flourLink.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_STEP_NOT_FOUND);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void CreateStepIngredient_UTCID05() {
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(step2.getId(), UUID.randomUUID(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_INGREDIENT_NOT_FOUND);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void CreateStepIngredient_UTCID06() {
        RecipeIngredient foreign = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(recipe2).ingredient(flour).quantity(BigDecimal.TEN).build();
        when(recipeIngredientRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertCode(() -> stepIngredientService.create(new RecipeStepIngredientRequest(step2.getId(), foreign.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void CreateStepIngredient_UTCID07() {
        flourStepLinks(false);
        assertCode(() -> stepIngredientService.create(stepFlour(step1, "10", null)), RecipeErrorCode.STEP_INGREDIENT_DUPLICATE);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void CreateStepIngredient_UTCID08() {
        flourStepLinks(false);
        assertCode(() -> stepIngredientService.create(stepFlour(step2, "60", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateStepIngredient_UTCID01() {
        flourStepLinks(true);
        assertThat(stepIngredientService.update(l1.getId(), stepFlour(step1, "100", null)).getQuantity()).isEqualByComparingTo("100");
    }

    @Test
    void UpdateStepIngredient_UTCID02() {
        flourStepLinks(true);
        assertThat(stepIngredientService.update(l1.getId(), stepFlour(step1, "150", null)).getQuantity()).isEqualByComparingTo("150");
    }

    @Test
    void UpdateStepIngredient_UTCID03() {
        flourStepLinks(true);
        assertCode(() -> stepIngredientService.update(l1.getId(), stepFlour(step1, "160", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateStepIngredient_UTCID04() {
        flourStepLinks(true);
        assertCode(() -> stepIngredientService.update(l1.getId(), stepFlour(step2, "10", null)), RecipeErrorCode.STEP_INGREDIENT_DUPLICATE);
        verify(stepIngredientRepository, never()).save(any());
    }

    @Test
    void UpdateStepIngredient_UTCID05() {
        assertCode(() -> stepIngredientService.update(UUID.randomUUID(), stepFlour(step1, "10", null)),
                RecipeErrorCode.RECIPE_STEP_INGREDIENT_NOT_FOUND);
    }

    @Test
    void DeleteStepIngredient_UTCID01() {
        flourStepLinks(false);
        stepIngredientService.delete(l1.getId());
        verify(stepIngredientRepository).delete(l1);
    }

    @Test
    void DeleteStepIngredient_UTCID02() {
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

    @Test
    void CreateStepTool_UTCID01() {
        bowlStepLinks(false);
        RecipeStepToolResponse response = stepToolService.create(stepBowl(step2, "1", " to "));
        assertThat(response.getNote()).isEqualTo("to");
    }

    @Test
    void CreateStepTool_UTCID02() {
        bowlStepLinks(false);
        assertThat(stepToolService.create(stepBowl(step2, "2", null)).getQuantity()).isEqualByComparingTo("2");
    }

    @Test
    void CreateStepTool_UTCID03() {
        bowlStepLinks(false);
        assertCode(() -> stepToolService.create(stepBowl(step2, "3", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void CreateStepTool_UTCID04() {
        bowlStepLinks(false);
        assertCode(() -> stepToolService.create(stepBowl(step1, "1", null)), RecipeErrorCode.STEP_TOOL_DUPLICATE);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void CreateStepTool_UTCID05() {
        RecipeTool foreign = RecipeTool.builder().id(UUID.randomUUID()).recipe(recipe2).tool(bowl).quantity(BigDecimal.TEN).build();
        when(recipeToolRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(step2.getId(), foreign.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void CreateStepTool_UTCID06() {
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(UUID.randomUUID(), bowlLink.getId(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_STEP_NOT_FOUND);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void CreateStepTool_UTCID07() {
        assertCode(() -> stepToolService.create(new RecipeStepToolRequest(step2.getId(), UUID.randomUUID(), BigDecimal.ONE, null)),
                RecipeErrorCode.RECIPE_TOOL_NOT_FOUND);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void UpdateStepTool_UTCID01() {
        bowlStepLinks(true);
        assertThat(stepToolService.update(t1.getId(), stepBowl(step1, "1", "ghi chú")).getNote()).isEqualTo("ghi chú");
    }

    @Test
    void UpdateStepTool_UTCID02() {
        bowlStepLinks(true);
        assertThat(stepToolService.update(t1.getId(), stepBowl(step1, "2", null)).getQuantity()).isEqualByComparingTo("2");
    }

    @Test
    void UpdateStepTool_UTCID03() {
        bowlStepLinks(true);
        assertCode(() -> stepToolService.update(t1.getId(), stepBowl(step1, "3", null)), RecipeErrorCode.STEP_QUANTITY_EXCEEDS_RECIPE);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void UpdateStepTool_UTCID04() {
        bowlStepLinks(true);
        assertCode(() -> stepToolService.update(t1.getId(), stepBowl(step2, "1", null)), RecipeErrorCode.STEP_TOOL_DUPLICATE);
        verify(stepToolRepository, never()).save(any());
    }

    @Test
    void UpdateStepTool_UTCID05() {
        assertCode(() -> stepToolService.update(UUID.randomUUID(), stepBowl(step1, "1", null)), RecipeErrorCode.RECIPE_STEP_TOOL_NOT_FOUND);
    }

    @Test
    void DeleteStepTool_UTCID01() {
        bowlStepLinks(false);
        stepToolService.delete(t1.getId());
        verify(stepToolRepository).delete(t1);
    }

    @Test
    void DeleteStepTool_UTCID02() {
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

    @Test
    void GetAllRecipeTools_UTCID01() {
        when(recipeToolRepository.findAll()).thenReturn(List.of(bowlLink, whiskLink));
        assertThat(toolService.getAll()).extracting(RecipeToolResponse::getToolName).containsExactly("Bowl", "Whisk");
        verify(recipeToolRepository, never()).findByRecipe_RecipeStatus(any());
    }

    @Test
    void GetAllRecipeTools_UTCID02() {
        asCustomer();
        when(recipeToolRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(bowlLink));
        assertThat(toolService.getAll()).hasSize(1);
        verify(recipeToolRepository, never()).findAll();
    }

    @Test
    void GetAllRecipeTools_UTCID03() {
        asCustomer();
        when(recipeToolRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(toolService.getAll()).isEmpty();
    }

    @Test
    void GetRecipeToolsByRecipe_UTCID01() {
        when(recipeToolRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(bowlLink, whiskLink));
        assertThat(toolService.getByRecipe(recipe.getId())).hasSize(2)
                .allSatisfy(t -> assertThat(t.getRecipeId()).isEqualTo(recipe.getId()));
    }

    @Test
    void GetRecipeToolsByRecipe_UTCID02() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(recipeToolRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(bowlLink));
        assertThat(toolService.getByRecipe(recipe.getId())).hasSize(1);
    }

    @Test
    void GetRecipeToolsByRecipe_UTCID03() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> toolService.getByRecipe(recipe.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(recipeToolRepository, never()).findByRecipe_Id(any());
    }

    @Test
    void GetRecipeToolsByRecipe_UTCID04() {
        asCustomer();
        assertCode(() -> toolService.getByRecipe(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    @Test
    void GetRecipeToolsByRecipe_UTCID05() {
        when(recipeToolRepository.findByRecipe_Id(recipe2.getId())).thenReturn(List.of());
        assertThat(toolService.getByRecipe(recipe2.getId())).isEmpty();
    }

    @Test
    void GetAllRecipeIngredients_UTCID01() {
        when(recipeIngredientRepository.findAll()).thenReturn(List.of(flourLink, sugarLink));
        assertThat(ingredientService.getAll()).extracting(RecipeIngredientResponse::getIngredientName)
                .containsExactly("Flour", "Sugar");
        verify(recipeIngredientRepository, never()).findByRecipe_RecipeStatus(any());
    }

    @Test
    void GetAllRecipeIngredients_UTCID02() {
        asCustomer();
        when(recipeIngredientRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(flourLink));
        assertThat(ingredientService.getAll()).hasSize(1);
        verify(recipeIngredientRepository, never()).findAll();
    }

    @Test
    void GetAllRecipeIngredients_UTCID03() {
        asCustomer();
        when(recipeIngredientRepository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(ingredientService.getAll()).isEmpty();
    }

    @Test
    void GetRecipeIngredientsByRecipe_UTCID01() {
        when(recipeIngredientRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(flourLink, sugarLink));
        assertThat(ingredientService.getByRecipe(recipe.getId())).hasSize(2)
                .allSatisfy(i -> assertThat(i.getRecipeId()).isEqualTo(recipe.getId()));
    }

    @Test
    void GetRecipeIngredientsByRecipe_UTCID02() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(recipeIngredientRepository.findByRecipe_Id(recipe.getId())).thenReturn(List.of(flourLink));
        assertThat(ingredientService.getByRecipe(recipe.getId())).hasSize(1);
    }

    @Test
    void GetRecipeIngredientsByRecipe_UTCID03() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> ingredientService.getByRecipe(recipe.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(recipeIngredientRepository, never()).findByRecipe_Id(any());
    }

    @Test
    void GetRecipeIngredientsByRecipe_UTCID04() {
        asCustomer();
        assertCode(() -> ingredientService.getByRecipe(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    @Test
    void GetRecipeIngredientsByRecipe_UTCID05() {
        when(recipeIngredientRepository.findByRecipe_Id(recipe2.getId())).thenReturn(List.of());
        assertThat(ingredientService.getByRecipe(recipe2.getId())).isEmpty();
    }

    @Test
    void GetAllStepTools_UTCID01() {
        when(stepToolRepository.findAll()).thenReturn(List.of(stepBowl(step1), stepBowl(step2)));
        assertThat(stepToolService.getAll()).hasSize(2);
        verify(stepToolRepository, never()).findByRecipeStep_Recipe_RecipeStatus(any());
    }

    @Test
    void GetAllStepTools_UTCID02() {
        asCustomer();
        when(stepToolRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(stepBowl(step1)));
        assertThat(stepToolService.getAll()).hasSize(1);
        verify(stepToolRepository, never()).findAll();
    }

    @Test
    void GetAllStepTools_UTCID03() {
        asCustomer();
        when(stepToolRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(stepToolService.getAll()).isEmpty();
    }

    @Test
    void GetStepToolById_UTCID01() {
        RecipeStepTool link = stepBowl(step1);
        when(stepToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        RecipeStepToolResponse response = stepToolService.getById(link.getId());
        assertThat(response.getToolName()).isEqualTo("Bowl");
        assertThat(response.getRecipeStepId()).isEqualTo(step1.getId());
        assertThat(response.getQuantity()).isEqualByComparingTo("1");
    }

    @Test
    void GetStepToolById_UTCID02() {
        assertCode(() -> stepToolService.getById(UUID.randomUUID()), RecipeErrorCode.RECIPE_STEP_TOOL_NOT_FOUND);
    }

    @Test
    void GetStepToolById_UTCID03() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        RecipeStepTool link = stepBowl(step1);
        when(stepToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertThat(stepToolService.getById(link.getId()).getToolName()).isEqualTo("Bowl");
    }

    @Test
    void GetStepToolById_UTCID04() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        RecipeStepTool link = stepBowl(step1);
        when(stepToolRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertCode(() -> stepToolService.getById(link.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    @Test
    void GetStepToolsByStep_UTCID01() {
        when(stepToolRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepBowl(step1)));
        assertThat(stepToolService.getByRecipeStep(step1.getId())).hasSize(1)
                .allSatisfy(t -> assertThat(t.getRecipeStepId()).isEqualTo(step1.getId()));
    }

    @Test
    void GetStepToolsByStep_UTCID02() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(stepToolRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepBowl(step1)));
        assertThat(stepToolService.getByRecipeStep(step1.getId())).hasSize(1);
    }

    @Test
    void GetStepToolsByStep_UTCID03() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> stepToolService.getByRecipeStep(step1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(stepToolRepository, never()).findByRecipeStep_Id(any());
    }

    @Test
    void GetStepToolsByStep_UTCID04() {
        asCustomer();
        assertCode(() -> stepToolService.getByRecipeStep(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    @Test
    void GetStepToolsByStep_UTCID05() {
        when(stepToolRepository.findByRecipeStep_Id(step2.getId())).thenReturn(List.of());
        assertThat(stepToolService.getByRecipeStep(step2.getId())).isEmpty();
    }

    @Test
    void GetAllStepIngredients_UTCID01() {
        when(stepIngredientRepository.findAll()).thenReturn(List.of(stepFlour(step1), stepFlour(step2)));
        assertThat(stepIngredientService.getAll()).hasSize(2);
        verify(stepIngredientRepository, never()).findByRecipeStep_Recipe_RecipeStatus(any());
    }

    @Test
    void GetAllStepIngredients_UTCID02() {
        asCustomer();
        when(stepIngredientRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of(stepFlour(step1)));
        assertThat(stepIngredientService.getAll()).hasSize(1);
        verify(stepIngredientRepository, never()).findAll();
    }

    @Test
    void GetAllStepIngredients_UTCID03() {
        asCustomer();
        when(stepIngredientRepository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED)).thenReturn(List.of());
        assertThat(stepIngredientService.getAll()).isEmpty();
    }

    @Test
    void GetStepIngredientById_UTCID01() {
        RecipeStepIngredient link = stepFlour(step1);
        when(stepIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        RecipeStepIngredientResponse response = stepIngredientService.getById(link.getId());
        assertThat(response.getIngredientName()).isEqualTo("Flour");
        assertThat(response.getUnitName()).isEqualTo("g");
        assertThat(response.getQuantity()).isEqualByComparingTo("100");
    }

    @Test
    void GetStepIngredientById_UTCID02() {
        assertCode(() -> stepIngredientService.getById(UUID.randomUUID()), RecipeErrorCode.RECIPE_STEP_INGREDIENT_NOT_FOUND);
    }

    @Test
    void GetStepIngredientById_UTCID03() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        RecipeStepIngredient link = stepFlour(step1);
        when(stepIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertThat(stepIngredientService.getById(link.getId()).getIngredientName()).isEqualTo("Flour");
    }

    @Test
    void GetStepIngredientById_UTCID04() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        RecipeStepIngredient link = stepFlour(step1);
        when(stepIngredientRepository.findById(link.getId())).thenReturn(Optional.of(link));
        assertCode(() -> stepIngredientService.getById(link.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    @Test
    void GetStepIngredientsByStep_UTCID01() {
        when(stepIngredientRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepFlour(step1)));
        assertThat(stepIngredientService.getByRecipeStep(step1.getId())).hasSize(1)
                .allSatisfy(i -> assertThat(i.getRecipeStepId()).isEqualTo(step1.getId()));
    }

    @Test
    void GetStepIngredientsByStep_UTCID02() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.PUBLISHED);
        when(stepIngredientRepository.findByRecipeStep_Id(step1.getId())).thenReturn(List.of(stepFlour(step1)));
        assertThat(stepIngredientService.getByRecipeStep(step1.getId())).hasSize(1);
    }

    @Test
    void GetStepIngredientsByStep_UTCID03() {
        asCustomer();
        recipe.setRecipeStatus(RecipeStatus.DRAFT);
        assertCode(() -> stepIngredientService.getByRecipeStep(step1.getId()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        verify(stepIngredientRepository, never()).findByRecipeStep_Id(any());
    }

    @Test
    void GetStepIngredientsByStep_UTCID04() {
        asCustomer();
        assertCode(() -> stepIngredientService.getByRecipeStep(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_PUBLISHED);
    }

    @Test
    void GetStepIngredientsByStep_UTCID05() {
        when(stepIngredientRepository.findByRecipeStep_Id(step2.getId())).thenReturn(List.of());
        assertThat(stepIngredientService.getByRecipeStep(step2.getId())).isEmpty();
    }
}
