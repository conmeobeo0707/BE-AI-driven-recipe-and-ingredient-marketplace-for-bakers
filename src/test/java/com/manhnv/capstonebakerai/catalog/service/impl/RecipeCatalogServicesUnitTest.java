package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.catalog.service.CatalogUsageCounter;
import com.manhnv.capstonebakerai.recipe.service.impl.RecipeCatalogUsageCounter;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.exception.AllergenErrorCode;
import com.manhnv.capstonebakerai.allergen.service.IngredientAllergenService;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.RecipeCategoryRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.dto.request.SaveIngredientAliasRequest;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.exception.IngredientAliasErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientAliasService;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeCatalogServicesUnitTest {

    private final RecipeCategoryRepository categoryRepository = mock(RecipeCategoryRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final IngredientAliasRepository aliasRepository = mock(IngredientAliasRepository.class);
    private final IngredientNormalizer normalizer = new IngredientNormalizer();
    private final IngredientAllergenService ingredientAllergenService = mock(IngredientAllergenService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);

    private final CatalogUsageCounter usageCounter = new RecipeCatalogUsageCounter(recipeIngredientRepository, recipeToolRepository);
    private final RecipeCategoryServiceImpl categoryService = new RecipeCategoryServiceImpl(categoryRepository, normalizer);
    private final ToolServiceImpl toolService = new ToolServiceImpl(toolRepository, usageCounter, normalizer);
    private final IngredientServiceImpl ingredientService = new IngredientServiceImpl(ingredientRepository, usageCounter,
            new IngredientAliasServiceImpl(aliasRepository, ingredientRepository, normalizer), normalizer,
            ingredientAllergenService, eventPublisher);

    private final Pageable pageable = PageRequest.of(0, 10);
    private final RecipeCategory c1 = RecipeCategory.builder().id(UUID.randomUUID()).name("Bánh ngọt").build();
    private final RecipeCategory c2 = RecipeCategory.builder().id(UUID.randomUUID()).name("Bánh mì").build();
    private final Tool t1 = Tool.builder().id(UUID.randomUUID()).name("Tô trộn").build();
    private final Tool t2 = Tool.builder().id(UUID.randomUUID()).name("Phới lồng").build();
    private final Ingredient i1 = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Ingredient i2 = Ingredient.builder().id(UUID.randomUUID()).name("Đường").build();

    @BeforeEach
    void setUp() {
        when(categoryRepository.findById(c1.getId())).thenReturn(Optional.of(c1));
        when(categoryRepository.existsById(c1.getId())).thenReturn(true);
        when(categoryRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(categoryRepository.existsByNormalizedName("Bánh ngọt")).thenReturn(true);
        when(categoryRepository.existsByNormalizedName("bánh ngọt")).thenReturn(true);
        when(categoryRepository.existsByNormalizedNameAndIdNot("bánh mì", c1.getId())).thenReturn(true);
        when(toolRepository.findById(t1.getId())).thenReturn(Optional.of(t1));
        when(toolRepository.existsById(t1.getId())).thenReturn(true);
        when(toolRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Tool tool = inv.getArgument(0);
            if (tool != null && tool.getId() == null) {
                tool.setId(UUID.randomUUID());
            }
            return tool;
        });
        when(toolRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(t1));
        when(toolRepository.existsByNormalizedNameAndIdNot("phới lồng", t1.getId())).thenReturn(true);
        when(ingredientRepository.findById(i1.getId())).thenReturn(Optional.of(i1));
        when(ingredientRepository.findById(i2.getId())).thenReturn(Optional.of(i2));
        when(ingredientRepository.existsById(i1.getId())).thenReturn(true);
        when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(i1, i2));
        when(ingredientRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Ingredient ingredient = inv.getArgument(0);
            if (ingredient.getId() == null) {
                ingredient.setId(UUID.randomUUID());
                when(ingredientRepository.findById(ingredient.getId())).thenReturn(Optional.of(ingredient));
            }
            return ingredient;
        });
        IngredientAlias flourAlias = alias(i1, "flour", "flour");
        IngredientAlias botAlias = alias(i1, "bột", "bot");
        when(aliasRepository.findByNormalizedAlias("flour")).thenReturn(Optional.of(flourAlias));
        when(aliasRepository.findAllByIngredient_IdOrderByAliasAsc(i1.getId())).thenReturn(List.of(botAlias, flourAlias));
        when(aliasRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static IngredientAlias alias(Ingredient ingredient, String alias, String normalized) {
        IngredientAlias entity = new IngredientAlias();
        entity.setId(UUID.randomUUID());
        entity.setIngredient(ingredient);
        entity.setAlias(alias);
        entity.setNormalizedAlias(normalized);
        return entity;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private <T> Page<T> page(int count, Function<Integer, T> factory) {
        List<T> content = new ArrayList<>();
        for (int i = 0; i < count; i++) content.add(factory.apply(i));
        return new PageImpl<>(content, pageable, count);
    }

    private Page<RecipeCategory> categories(int count) {
        return page(count, i -> RecipeCategory.builder().id(UUID.randomUUID()).name("C" + i).build());
    }

    private Page<Tool> tools(int count) {
        return page(count, i -> Tool.builder().id(UUID.randomUUID()).name("T" + i).build());
    }

    private Page<Ingredient> ingredients(int count) {
        return page(count, i -> Ingredient.builder().id(UUID.randomUUID()).name("I" + i).build());
    }

    // UTCID01
    @Test
    void getRecipeCategoryById_existingCategory_shouldReturnIt() {
        assertThat(categoryService.getById(c1.getId()).getName()).isEqualTo("Bánh ngọt");
    }

    // UTCID02
    @Test
    void getRecipeCategoryById_unknownId_shouldThrowCategoryNotFound() {
        assertCode(() -> categoryService.getById(UUID.randomUUID()), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
    }

    // UTCID01
    @Test
    void createRecipeCategory_newName_shouldCreateCategory() {
        assertThat(categoryService.create(new RecipeCategoryRequest("Bánh mì")).getName()).isEqualTo("Bánh mì");
    }

    // UTCID02
    @Test
    void createRecipeCategory_nameWithSurroundingSpaces_shouldTrimName() {
        assertThat(categoryService.create(new RecipeCategoryRequest("  Bánh mì  ")).getName()).isEqualTo("Bánh mì");
    }

    // UTCID03
    @Test
    void createRecipeCategory_oneCharacterName_shouldCreateCategory() {
        assertThat(categoryService.create(new RecipeCategoryRequest("A")).getName()).isEqualTo("A");
    }

    // UTCID04
    @Test
    void createRecipeCategory_nullName_shouldThrowNameRequired() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest(null)), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    // UTCID05
    @Test
    void createRecipeCategory_blankName_shouldThrowNameRequired() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("   ")), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    // UTCID06
    @Test
    void createRecipeCategory_existingNameInLowercase_shouldThrowNameAlreadyExists() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("bánh ngọt")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    // UTCID07
    @Test
    void createRecipeCategory_uniqueConstraintViolatedOnSave_shouldThrowNameAlreadyExists() {
        when(categoryRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("Bánh kem")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
    }

    // UTCID08
    @Test
    void createRecipeCategory_exactExistingName_shouldThrowNameAlreadyExists() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("Bánh ngọt")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    // UTCID01
    @Test
    void updateRecipeCategory_newName_shouldRenameCategory() {
        assertThat(categoryService.update(c1.getId(), new RecipeCategoryRequest("Bánh ngọt Pháp")).getName()).isEqualTo("Bánh ngọt Pháp");
    }

    // UTCID02
    @Test
    void updateRecipeCategory_sameName_shouldKeepName() {
        assertThat(categoryService.update(c1.getId(), new RecipeCategoryRequest("Bánh ngọt")).getName()).isEqualTo("Bánh ngọt");
    }

    // UTCID03
    @Test
    void updateRecipeCategory_nameOfAnotherCategory_shouldThrowNameAlreadyExists() {
        assertCode(() -> categoryService.update(c1.getId(), new RecipeCategoryRequest("bánh mì")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        assertThat(c1.getName()).isEqualTo("Bánh ngọt");
    }

    // UTCID04
    @Test
    void updateRecipeCategory_emptyName_shouldThrowNameRequired() {
        assertCode(() -> categoryService.update(c1.getId(), new RecipeCategoryRequest("")), RecipeCatalogErrorCode.NAME_REQUIRED);
        assertThat(c1.getName()).isEqualTo("Bánh ngọt");
    }

    // UTCID05
    @Test
    void updateRecipeCategory_unknownId_shouldThrowCategoryNotFound() {
        assertCode(() -> categoryService.update(UUID.randomUUID(), new RecipeCategoryRequest("X")), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
    }

    // UTCID01
    @Test
    void deleteRecipeCategory_unusedCategory_shouldDeleteIt() {
        categoryService.delete(c1.getId());
        verify(categoryRepository).deleteById(c1.getId());
    }

    // UTCID02
    @Test
    void deleteRecipeCategory_unknownId_shouldThrowCategoryNotFound() {
        assertCode(() -> categoryService.delete(UUID.randomUUID()), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
        verify(categoryRepository, never()).deleteById(any());
    }

    // UTCID03
    @Test
    void deleteRecipeCategory_usedByRecipes_shouldThrowCategoryInUse() {
        when(categoryRepository.isUsedByRecipes(c1.getId())).thenReturn(true);
        assertCode(() -> categoryService.delete(c1.getId()), RecipeCatalogErrorCode.CATEGORY_IN_USE);
        verify(categoryRepository, never()).deleteById(any());
    }

    // UTCID01
    @Test
    void getAllRecipeCategories_noKeyword_shouldReturnAllCategories() {
        when(categoryRepository.findAll(any(Pageable.class))).thenReturn(categories(3));
        assertThat(categoryService.getAll(null, pageable).getTotalElements()).isEqualTo(3);
    }

    // UTCID02
    @Test
    void getAllRecipeCategories_keyword_shouldSearchByName() {
        when(categoryRepository.findByNameContainingIgnoreCase(eq("BÁNH"), any())).thenReturn(categories(2));
        assertThat(categoryService.getAll("BÁNH", pageable).getContent()).hasSize(2);
    }

    // UTCID03
    @Test
    void getAllRecipeCategories_blankKeyword_shouldReturnAllWithoutSearching() {
        when(categoryRepository.findAll(any(Pageable.class))).thenReturn(categories(3));
        assertThat(categoryService.getAll("  ", pageable).getContent()).hasSize(3);
        verify(categoryRepository, never()).findByNameContainingIgnoreCase(any(), any());
    }

    // UTCID04
    @Test
    void getAllRecipeCategories_keywordWithoutMatch_shouldReturnEmptyPage() {
        when(categoryRepository.findByNameContainingIgnoreCase(eq("pizza"), any())).thenReturn(categories(0));
        assertThat(categoryService.getAll("pizza", pageable).getContent()).isEmpty();
    }

    // UTCID01
    @Test
    void getAllTools_noKeyword_shouldReturnPublishedTools() {
        when(toolRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(tools(3));
        assertThat(toolService.getAll(null, null, pageable).getContent()).hasSize(3);
    }

    // UTCID02
    @Test
    void getAllTools_keyword_shouldSearchPublishedToolsByName() {
        when(toolRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("tô"), any())).thenReturn(tools(1));
        assertThat(toolService.getAll(null, "tô", pageable).getContent()).hasSize(1);
    }

    // UTCID03
    @Test
    void getAllTools_emptyKeyword_shouldReturnAllWithoutSearching() {
        when(toolRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(tools(3));
        assertThat(toolService.getAll(null, "", pageable).getContent()).hasSize(3);
        verify(toolRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    // UTCID04
    @Test
    void getAllTools_keywordWithoutMatch_shouldReturnEmptyPage() {
        when(toolRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("máy xay"), any())).thenReturn(tools(0));
        assertThat(toolService.getAll(null, "máy xay", pageable).getContent()).isEmpty();
    }

    // UTCID01
    @Test
    void getToolById_existingTool_shouldReturnIt() {
        assertThat(toolService.getById(t1.getId()).getName()).isEqualTo("Tô trộn");
    }

    // UTCID02
    @Test
    void getToolById_unknownId_shouldThrowToolNotFound() {
        assertCode(() -> toolService.getById(UUID.randomUUID()), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    // UTCID01
    @Test
    void createTool_newName_shouldCreateTool() {
        assertThat(toolService.create(new ToolRequest("Phới lồng")).getName()).isEqualTo("Phới lồng");
    }

    // UTCID02
    @Test
    void createTool_nameWithSurroundingSpaces_shouldTrimName() {
        assertThat(toolService.create(new ToolRequest("  Phới lồng ")).getName()).isEqualTo("Phới lồng");
    }

    // UTCID03
    @Test
    void createTool_nullName_shouldThrowNameRequired() {
        assertCode(() -> toolService.create(new ToolRequest(null)), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    // UTCID04
    @Test
    void createTool_emptyName_shouldThrowNameRequired() {
        assertCode(() -> toolService.create(new ToolRequest("")), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    // UTCID05
    @Test
    void createTool_existingNameInUppercase_shouldThrowNameAlreadyExists() {
        assertCode(() -> toolService.create(new ToolRequest("TÔ TRỘN")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    // UTCID06
    @Test
    void createTool_uniqueConstraintViolatedOnSave_shouldThrowNameAlreadyExists() {
        when(toolRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        assertCode(() -> toolService.create(new ToolRequest("Khuôn")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
    }

    // UTCID01
    @Test
    void updateTool_newName_shouldRenameTool() {
        assertThat(toolService.update(t1.getId(), new ToolRequest("Tô inox")).getName()).isEqualTo("Tô inox");
    }

    // UTCID02
    @Test
    void updateTool_sameName_shouldKeepName() {
        assertThat(toolService.update(t1.getId(), new ToolRequest("Tô trộn")).getName()).isEqualTo("Tô trộn");
    }

    // UTCID03
    @Test
    void updateTool_nameOfAnotherTool_shouldThrowNameAlreadyExists() {
        assertCode(() -> toolService.update(t1.getId(), new ToolRequest("phới lồng")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
        assertThat(t1.getName()).isEqualTo("Tô trộn");
    }

    // UTCID04
    @Test
    void updateTool_blankName_shouldThrowNameRequired() {
        assertCode(() -> toolService.update(t1.getId(), new ToolRequest("   ")), RecipeCatalogErrorCode.NAME_REQUIRED);
        assertThat(t1.getName()).isEqualTo("Tô trộn");
    }

    // UTCID05
    @Test
    void updateTool_unknownId_shouldThrowToolNotFound() {
        assertCode(() -> toolService.update(UUID.randomUUID(), new ToolRequest("X")), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    // UTCID01
    @Test
    void deleteTool_unusedTool_shouldDeleteIt() {
        toolService.delete(t1.getId());
        verify(toolRepository).delete(t1);
    }

    // UTCID02
    @Test
    void deleteTool_unknownId_shouldThrowToolNotFound() {
        assertCode(() -> toolService.delete(UUID.randomUUID()), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
        verify(toolRepository, never()).delete(any());
    }

    // UTCID03
    @Test
    void deleteTool_usedByRecipes_shouldThrowToolInUse() {
        when(recipeToolRepository.countByToolIds(List.of(t1.getId())))
                .thenReturn(List.<Object[]>of(new Object[]{t1.getId(), 3L}));
        assertCode(() -> toolService.delete(t1.getId()), RecipeCatalogErrorCode.TOOL_IN_USE);
        verify(toolRepository, never()).delete(any());
    }

    // UTCID01
    @Test
    void getAllIngredients_noKeyword_shouldReturnPublishedIngredients() {
        when(ingredientRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(ingredients(3));
        assertThat(ingredientService.getAll(null, null, null, false, pageable).getContent()).hasSize(3);
    }

    // UTCID02
    @Test
    void getAllIngredients_keyword_shouldSearchPublishedIngredientsByName() {
        when(ingredientRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("bột"), any())).thenReturn(ingredients(1));
        assertThat(ingredientService.getAll(null, "bột", null, false, pageable).getContent()).hasSize(1);
    }

    // UTCID03
    @Test
    void getAllIngredients_blankKeyword_shouldReturnAllWithoutSearching() {
        when(ingredientRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(ingredients(3));
        assertThat(ingredientService.getAll(null, " ", null, false, pageable).getContent()).hasSize(3);
        verify(ingredientRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    // UTCID04
    @Test
    void getAllIngredients_keywordWithoutMatch_shouldReturnEmptyPage() {
        when(ingredientRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("phô mai"), any())).thenReturn(ingredients(0));
        assertThat(ingredientService.getAll(null, "phô mai", null, false, pageable).getContent()).isEmpty();
    }

    // UTCID01
    @Test
    void getIngredientById_ingredientWithAliases_shouldReturnItsAliases() {
        assertThat(ingredientService.getById(i1.getId()).getAliases()).hasSize(2);
    }

    // UTCID02
    @Test
    void getIngredientById_ingredientWithoutAliases_shouldReturnEmptyAliases() {
        assertThat(ingredientService.getById(i2.getId()).getAliases()).isEmpty();
    }

    // UTCID03
    @Test
    void getIngredientById_unknownId_shouldThrowIngredientNotFound() {
        assertCode(() -> ingredientService.getById(UUID.randomUUID()), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    private IngredientRequest ingredient(String name, List<SaveIngredientAliasRequest> aliases) {
        return new IngredientRequest(name, aliases, null);
    }

    // UTCID01
    @Test
    void createIngredient_withAlias_shouldSaveIngredientAndAlias() {
        when(aliasRepository.findAllByIngredient_IdOrderByAliasAsc(any())).thenAnswer(inv -> List.of(
                alias(Ingredient.builder().id(inv.getArgument(0)).build(), "almond flour", "almond flour")));
        IngredientResponse response = ingredientService.create(ingredient("Bột hạnh nhân", List.of(new SaveIngredientAliasRequest("almond flour", "en"))));
        assertThat(response.getName()).isEqualTo("Bột hạnh nhân");
        assertThat(response.getAliases()).extracting(a -> a.alias()).containsExactly("almond flour");
        verify(aliasRepository).saveAndFlush(any());
    }

    // UTCID02
    @Test
    void createIngredient_withoutAliases_shouldCreateWithEmptyAliases() {
        IngredientResponse response = ingredientService.create(ingredient("Đường nâu", null));
        assertThat(response.getName()).isEqualTo("Đường nâu");
        assertThat(response.getAliases()).isEmpty();
    }

    // UTCID03
    @Test
    void createIngredient_nameOf150Characters_shouldBeAccepted() {
        String name = "B".repeat(150);
        IngredientResponse response = ingredientService.create(ingredient(name, null));
        assertThat(response.getName()).hasSize(150);
        assertThat(response.getAliases()).isEmpty();
    }

    // UTCID04
    @Test
    void createIngredient_nameOf151Characters_shouldThrowInvalidIngredientName() {
        assertCode(() -> ingredientService.create(ingredient("B".repeat(151), null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    // UTCID05
    @Test
    void createIngredient_onlySymbols_shouldThrowInvalidIngredientName() {
        assertCode(() -> ingredientService.create(ingredient("!!!", null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    // UTCID06
    @Test
    void createIngredient_existingNameInUppercase_shouldThrowNameAlreadyInUse() {
        assertCode(() -> ingredientService.create(ingredient("BỘT MÌ", null)), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void createIngredient_sameNameWithoutDiacritics_shouldCreateNewIngredient() {
        IngredientResponse response = ingredientService.create(ingredient("bot mi", null));
        assertThat(response.getName()).isEqualTo("bot mi");
        verify(ingredientRepository).saveAndFlush(any());
    }

    // UTCID07
    @Test
    void createIngredient_aliasOfAnotherIngredient_shouldThrowNameAlreadyInUse() {
        assertCode(() -> ingredientService.create(ingredient("Flour", null)), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    // UTCID08
    @Test
    void createIngredient_nullName_shouldThrowInvalidIngredientName() {
        assertCode(() -> ingredientService.create(ingredient(null, null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    // UTCID01
    @Test
    void updateIngredient_newName_shouldRenameAndKeepAliases() {
        IngredientResponse response = ingredientService.update(i1.getId(), ingredient("Bột mì đa dụng", null));
        assertThat(response.getName()).isEqualTo("Bột mì đa dụng");
        assertThat(response.getAliases()).hasSize(2);
    }

    // UTCID02
    @Test
    void updateIngredient_ownAliasAsName_shouldBeAllowed() {
        assertThat(ingredientService.update(i1.getId(), ingredient("Flour", null)).getName()).isEqualTo("Flour");
    }

    // UTCID03
    @Test
    void updateIngredient_nameOfAnotherIngredient_shouldThrowNameAlreadyInUse() {
        assertCode(() -> ingredientService.update(i1.getId(), ingredient("đường", null)), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        assertThat(i1.getName()).isEqualTo("Bột mì");
    }

    // UTCID04
    @Test
    void updateIngredient_emptyName_shouldThrowInvalidIngredientName() {
        assertCode(() -> ingredientService.update(i1.getId(), ingredient("", null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        assertThat(i1.getName()).isEqualTo("Bột mì");
    }

    // UTCID05
    @Test
    void updateIngredient_unknownId_shouldThrowIngredientNotFound() {
        assertCode(() -> ingredientService.update(UUID.randomUUID(), ingredient("X", null)), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    // UTCID01
    @Test
    void deleteIngredient_unusedIngredient_shouldDeleteIt() {
        ingredientService.delete(i1.getId());
        verify(ingredientRepository).delete(i1);
    }

    // UTCID02
    @Test
    void deleteIngredient_unknownId_shouldThrowIngredientNotFound() {
        assertCode(() -> ingredientService.delete(UUID.randomUUID()), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
        verify(ingredientRepository, never()).delete(any());
    }

    // UTCID03
    @Test
    void deleteIngredient_usedByRecipes_shouldThrowIngredientInUse() {
        when(recipeIngredientRepository.countByIngredientIds(List.of(i1.getId())))
                .thenReturn(List.<Object[]>of(new Object[]{i1.getId(), 50L}));
        assertCode(() -> ingredientService.delete(i1.getId()), IngredientAliasErrorCode.INGREDIENT_IN_USE);
        verify(ingredientRepository, never()).delete(any());
    }

    // ---------- allergens of an ingredient ----------

    private final AllergenResponse gluten = new AllergenResponse(UUID.randomUUID(), "Gluten", null, true);
    private final AllergenResponse milk = new AllergenResponse(UUID.randomUUID(), "Sữa", null, true);

    private IngredientRequest ingredientWithAllergens(String name, Set<UUID> allergenIds) {
        return new IngredientRequest(name, null, allergenIds);
    }

    // UTCID09
    @Test
    void createIngredient_withAllergens_shouldReplaceAndReturnAllergens() {
        when(ingredientAllergenService.getByIngredientId(any())).thenReturn(List.of(gluten, milk));

        IngredientResponse response = ingredientService.create(ingredientWithAllergens("Bánh quy bơ", Set.of(gluten.id(), milk.id())));

        verify(ingredientAllergenService).replace(response.getId(), Set.of(gluten.id(), milk.id()));
        assertThat(response.getAllergens()).containsExactly(gluten, milk);
    }

    // UTCID10
    @Test
    void createIngredient_invalidAllergen_shouldThrowInvalidAllergenSelection() {
        doThrow(new AppException(AllergenErrorCode.INVALID_ALLERGEN_SELECTION))
                .when(ingredientAllergenService).replace(any(), any());

        assertCode(() -> ingredientService.create(ingredientWithAllergens("Bánh quy bơ", Set.of(UUID.randomUUID()))),
                AllergenErrorCode.INVALID_ALLERGEN_SELECTION);
    }

    // UTCID06
    @Test
    void updateIngredient_allergensNotSent_shouldKeepExistingAllergens() {
        when(ingredientAllergenService.getByIngredientId(i1.getId())).thenReturn(List.of(gluten));

        IngredientResponse response = ingredientService.update(i1.getId(), ingredientWithAllergens("Bột mì", null));

        verify(ingredientAllergenService, never()).replace(any(), any());
        assertThat(response.getAllergens()).containsExactly(gluten);
    }

    // UTCID07
    @Test
    void updateIngredient_emptyAllergenSet_shouldClearAllergens() {
        ingredientService.update(i1.getId(), ingredientWithAllergens("Bột mì", Set.of()));

        verify(ingredientAllergenService).replace(i1.getId(), Set.of());
    }

    // UTCID04
    @Test
    void deleteIngredient_withAllergens_shouldRemoveAllergensBeforeDeleting() {
        ingredientService.delete(i2.getId());

        var order = inOrder(ingredientAllergenService, ingredientRepository);
        order.verify(ingredientAllergenService).removeAll(i2.getId());
        order.verify(ingredientRepository).delete(i2);
    }

    // UTCID05
    @Test
    void getAllIngredients_allergenFilterAndKeyword_shouldEscapeKeywordAndAttachAllergens() {
        Page<Ingredient> page = ingredients(2);
        Ingredient first = page.getContent().get(0);
        when(ingredientRepository.findByStatusAndAllergen(eq(CatalogStatus.PUBLISHED), eq("%bơ\\_50\\%%"), eq(gluten.id()), any()))
                .thenReturn(page);
        when(ingredientAllergenService.getByIngredientIds(List.of(first.getId(), page.getContent().get(1).getId())))
                .thenReturn(java.util.Map.of(first.getId(), List.of(gluten)));

        List<IngredientResponse> content = ingredientService.getAll(null, " Bơ_50% ", gluten.id(), false, pageable).getContent();

        assertThat(content.get(0).getAllergens()).containsExactly(gluten);
        assertThat(content.get(1).getAllergens()).isEmpty();
        verify(ingredientRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    // UTCID06
    @Test
    void getAllIngredients_missingAllergenInfo_shouldIgnoreAllergenFilter() {
        when(ingredientRepository.findByStatusWithoutAllergens(eq(CatalogStatus.PUBLISHED), eq("%"), any())).thenReturn(ingredients(3));

        assertThat(ingredientService.getAll(null, null, gluten.id(), true, pageable).getContent()).hasSize(3);
        verify(ingredientRepository, never()).findByStatusAndAllergen(any(), any(), any(), any());
    }

    private IngredientRequest ingredientWithVegetarian(String name, VegetarianStatus status) {
        return new IngredientRequest(name, null, null, status);
    }

    // UTCID11
    @Test
    void createIngredient_vegetarianStatusOrNull_shouldSaveTagOrUnknown() {
        IngredientResponse tagged = ingredientService.create(ingredientWithVegetarian("Gelatin", VegetarianStatus.NON_VEGETARIAN));
        IngredientResponse untagged = ingredientService.create(ingredientWithVegetarian("Vani", null));

        assertThat(tagged.getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
        assertThat(untagged.getVegetarianStatus()).isEqualTo(VegetarianStatus.UNKNOWN);
    }

    // UTCID08
    @Test
    void updateIngredient_vegetarianStatusNullOrValue_shouldKeepOrReplaceTag() {
        i1.setVegetarianStatus(VegetarianStatus.VEGETARIAN);

        // null keeps the tag; a value replaces it.
        assertThat(ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", null)).getVegetarianStatus())
                .isEqualTo(VegetarianStatus.VEGETARIAN);
        assertThat(ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", VegetarianStatus.NON_VEGETARIAN))
                .getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
        assertThat(i1.getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
    }

    // UTCID07
    @Test
    void getAllIngredients_vegetarianFilter_shouldSearchByVegetarianStatus() {
        when(ingredientRepository.findByStatusAndVegetarianStatus(eq(CatalogStatus.PUBLISHED), eq("%bột%"),
                eq(VegetarianStatus.UNKNOWN), any())).thenReturn(ingredients(2));

        assertThat(ingredientService.getAll(null, "Bột", null, false, VegetarianStatus.UNKNOWN, pageable).getContent())
                .hasSize(2);
        verify(ingredientRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    // UTCID08
    @Test
    void getAllIngredients_missingAllergenInfoAndVegetarianFilter_shouldUseMissingAllergenInfo() {
        when(ingredientRepository.findByStatusWithoutAllergens(eq(CatalogStatus.PUBLISHED), eq("%"), any())).thenReturn(ingredients(1));

        // missingAllergenInfo wins over the vegetarian filter.
        assertThat(ingredientService.getAll(null, null, null, true, VegetarianStatus.UNKNOWN, pageable).getContent()).hasSize(1);
        verify(ingredientRepository, never()).findByStatusAndVegetarianStatus(any(), any(), any(), any());
    }

    // UTCID14
    @Test
    void createIngredient_newIngredient_shouldNotPublishRecommendationEvent() {
        // A brand-new ingredient is in no recipe yet: recommendations are left alone.
        ingredientService.create(ingredientWithVegetarian("Bột hạnh nhân", VegetarianStatus.VEGETARIAN));
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // The event names the ingredient; the recommender checks whether a published recipe uses it.
    private void verifyEventFor(Ingredient ingredient) {
        verify(eventPublisher).publishEvent(new RecommendationDataChangedEvent(ingredient.getId()));
    }

    // UTCID09
    @Test
    void updateIngredient_vegetarianTagChanged_shouldPublishRecommendationEvent() {
        // Its vegetarian tag changed: the recommender is told which ingredient (after the commit).
        i1.setVegetarianStatus(VegetarianStatus.VEGETARIAN);
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", VegetarianStatus.NON_VEGETARIAN));
        verifyEventFor(i1);
    }

    // UTCID10
    @Test
    void updateIngredient_unchangedForm_shouldNotPublishRecommendationEvent() {
        // Staff saves the form unchanged: same name, tag and allergens, nothing to tell.
        i1.setVegetarianStatus(VegetarianStatus.VEGETARIAN);
        when(ingredientAllergenService.getByIngredientId(i1.getId())).thenReturn(List.of(gluten));
        ingredientService.update(i1.getId(), new IngredientRequest("Bột mì", null, Set.of(gluten.id()), VegetarianStatus.VEGETARIAN));
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // UTCID11
    @Test
    void updateIngredient_sameVegetarianTag_shouldNotPublishRecommendationEvent() {
        // The tag sent is the one it already has: nothing to tell.
        i1.setVegetarianStatus(VegetarianStatus.NON_VEGETARIAN);
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", VegetarianStatus.NON_VEGETARIAN));
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // UTCID12
    @Test
    void updateIngredient_differentAllergens_shouldReplaceAndPublishRecommendationEvent() {
        // Allergens count too: a different set is told, and the replace still runs.
        when(ingredientAllergenService.getByIngredientId(i1.getId())).thenReturn(List.of(gluten));
        ingredientService.update(i1.getId(), ingredientWithAllergens("Bột mì", Set.of(gluten.id(), milk.id())));
        verify(ingredientAllergenService).replace(i1.getId(), Set.of(gluten.id(), milk.id()));
        verifyEventFor(i1);
    }

    // UTCID13
    @Test
    void updateIngredient_onlyNameChanged_shouldPublishRecommendationEvent() {
        // Only the name changed: the recommender shows ingredient names, so it is told.
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì đa dụng", null));
        verifyEventFor(i1);
    }

    // UTCID14
    @Test
    void updateIngredient_sameNameAndNothingElseSent_shouldNotPublishRecommendationEvent() {
        // Tag and allergens not sent (both kept) and the same name: nothing to tell, allergens untouched.
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", null));
        verify(ingredientAllergenService, never()).replace(any(), any());
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }
}
