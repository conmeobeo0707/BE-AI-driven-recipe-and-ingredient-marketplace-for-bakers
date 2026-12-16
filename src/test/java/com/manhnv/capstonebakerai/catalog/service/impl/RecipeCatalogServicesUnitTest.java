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

    @Test
    void GetRecipeCategoryById_UTCID01() {
        assertThat(categoryService.getById(c1.getId()).getName()).isEqualTo("Bánh ngọt");
    }

    @Test
    void GetRecipeCategoryById_UTCID02() {
        assertCode(() -> categoryService.getById(UUID.randomUUID()), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    void CreateRecipeCategory_UTCID01() {
        assertThat(categoryService.create(new RecipeCategoryRequest("Bánh mì")).getName()).isEqualTo("Bánh mì");
    }

    @Test
    void CreateRecipeCategory_UTCID02() {
        assertThat(categoryService.create(new RecipeCategoryRequest("  Bánh mì  ")).getName()).isEqualTo("Bánh mì");
    }

    @Test
    void CreateRecipeCategory_UTCID03() {
        assertThat(categoryService.create(new RecipeCategoryRequest("A")).getName()).isEqualTo("A");
    }

    @Test
    void CreateRecipeCategory_UTCID04() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest(null)), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateRecipeCategory_UTCID05() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("   ")), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateRecipeCategory_UTCID06() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("bánh ngọt")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateRecipeCategory_UTCID07() {
        when(categoryRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("Bánh kem")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
    }

    @Test
    void CreateRecipeCategory_UTCID08() {
        assertCode(() -> categoryService.create(new RecipeCategoryRequest("Bánh ngọt")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        verify(categoryRepository, never()).saveAndFlush(any());
    }

    @Test
    void UpdateRecipeCategory_UTCID01() {
        assertThat(categoryService.update(c1.getId(), new RecipeCategoryRequest("Bánh ngọt Pháp")).getName()).isEqualTo("Bánh ngọt Pháp");
    }

    @Test
    void UpdateRecipeCategory_UTCID02() {
        assertThat(categoryService.update(c1.getId(), new RecipeCategoryRequest("Bánh ngọt")).getName()).isEqualTo("Bánh ngọt");
    }

    @Test
    void UpdateRecipeCategory_UTCID03() {
        assertCode(() -> categoryService.update(c1.getId(), new RecipeCategoryRequest("bánh mì")), RecipeCatalogErrorCode.CATEGORY_NAME_ALREADY_EXISTS);
        assertThat(c1.getName()).isEqualTo("Bánh ngọt");
    }

    @Test
    void UpdateRecipeCategory_UTCID04() {
        assertCode(() -> categoryService.update(c1.getId(), new RecipeCategoryRequest("")), RecipeCatalogErrorCode.NAME_REQUIRED);
        assertThat(c1.getName()).isEqualTo("Bánh ngọt");
    }

    @Test
    void UpdateRecipeCategory_UTCID05() {
        assertCode(() -> categoryService.update(UUID.randomUUID(), new RecipeCategoryRequest("X")), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    void DeleteRecipeCategory_UTCID01() {
        categoryService.delete(c1.getId());
        verify(categoryRepository).deleteById(c1.getId());
    }

    @Test
    void DeleteRecipeCategory_UTCID02() {
        assertCode(() -> categoryService.delete(UUID.randomUUID()), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
        verify(categoryRepository, never()).deleteById(any());
    }

    @Test
    void DeleteRecipeCategory_UTCID03() {
        when(categoryRepository.isUsedByRecipes(c1.getId())).thenReturn(true);
        assertCode(() -> categoryService.delete(c1.getId()), RecipeCatalogErrorCode.CATEGORY_IN_USE);
        verify(categoryRepository, never()).deleteById(any());
    }

    @Test
    void GetAllRecipeCategories_UTCID01() {
        when(categoryRepository.findAll(any(Pageable.class))).thenReturn(categories(3));
        assertThat(categoryService.getAll(null, pageable).getTotalElements()).isEqualTo(3);
    }

    @Test
    void GetAllRecipeCategories_UTCID02() {
        when(categoryRepository.findByNameContainingIgnoreCase(eq("BÁNH"), any())).thenReturn(categories(2));
        assertThat(categoryService.getAll("BÁNH", pageable).getContent()).hasSize(2);
    }

    @Test
    void GetAllRecipeCategories_UTCID03() {
        when(categoryRepository.findAll(any(Pageable.class))).thenReturn(categories(3));
        assertThat(categoryService.getAll("  ", pageable).getContent()).hasSize(3);
        verify(categoryRepository, never()).findByNameContainingIgnoreCase(any(), any());
    }

    @Test
    void GetAllRecipeCategories_UTCID04() {
        when(categoryRepository.findByNameContainingIgnoreCase(eq("pizza"), any())).thenReturn(categories(0));
        assertThat(categoryService.getAll("pizza", pageable).getContent()).isEmpty();
    }

    @Test
    void GetAllTools_UTCID01() {
        when(toolRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(tools(3));
        assertThat(toolService.getAll(null, null, pageable).getContent()).hasSize(3);
    }

    @Test
    void GetAllTools_UTCID02() {
        when(toolRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("tô"), any())).thenReturn(tools(1));
        assertThat(toolService.getAll(null, "tô", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetAllTools_UTCID03() {
        when(toolRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(tools(3));
        assertThat(toolService.getAll(null, "", pageable).getContent()).hasSize(3);
        verify(toolRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    @Test
    void GetAllTools_UTCID04() {
        when(toolRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("máy xay"), any())).thenReturn(tools(0));
        assertThat(toolService.getAll(null, "máy xay", pageable).getContent()).isEmpty();
    }

    @Test
    void GetToolById_UTCID01() {
        assertThat(toolService.getById(t1.getId()).getName()).isEqualTo("Tô trộn");
    }

    @Test
    void GetToolById_UTCID02() {
        assertCode(() -> toolService.getById(UUID.randomUUID()), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    @Test
    void CreateTool_UTCID01() {
        assertThat(toolService.create(new ToolRequest("Phới lồng")).getName()).isEqualTo("Phới lồng");
    }

    @Test
    void CreateTool_UTCID02() {
        assertThat(toolService.create(new ToolRequest("  Phới lồng ")).getName()).isEqualTo("Phới lồng");
    }

    @Test
    void CreateTool_UTCID03() {
        assertCode(() -> toolService.create(new ToolRequest(null)), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateTool_UTCID04() {
        assertCode(() -> toolService.create(new ToolRequest("")), RecipeCatalogErrorCode.NAME_REQUIRED);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateTool_UTCID05() {
        assertCode(() -> toolService.create(new ToolRequest("TÔ TRỘN")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateTool_UTCID06() {
        when(toolRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        assertCode(() -> toolService.create(new ToolRequest("Khuôn")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
    }

    @Test
    void UpdateTool_UTCID01() {
        assertThat(toolService.update(t1.getId(), new ToolRequest("Tô inox")).getName()).isEqualTo("Tô inox");
    }

    @Test
    void UpdateTool_UTCID02() {
        assertThat(toolService.update(t1.getId(), new ToolRequest("Tô trộn")).getName()).isEqualTo("Tô trộn");
    }

    @Test
    void UpdateTool_UTCID03() {
        assertCode(() -> toolService.update(t1.getId(), new ToolRequest("phới lồng")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
        assertThat(t1.getName()).isEqualTo("Tô trộn");
    }

    @Test
    void UpdateTool_UTCID04() {
        assertCode(() -> toolService.update(t1.getId(), new ToolRequest("   ")), RecipeCatalogErrorCode.NAME_REQUIRED);
        assertThat(t1.getName()).isEqualTo("Tô trộn");
    }

    @Test
    void UpdateTool_UTCID05() {
        assertCode(() -> toolService.update(UUID.randomUUID(), new ToolRequest("X")), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    @Test
    void DeleteTool_UTCID01() {
        toolService.delete(t1.getId());
        verify(toolRepository).delete(t1);
    }

    @Test
    void DeleteTool_UTCID02() {
        assertCode(() -> toolService.delete(UUID.randomUUID()), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
        verify(toolRepository, never()).delete(any());
    }

    @Test
    void DeleteTool_UTCID03() {
        when(recipeToolRepository.countByToolIds(List.of(t1.getId())))
                .thenReturn(List.<Object[]>of(new Object[]{t1.getId(), 3L}));
        assertCode(() -> toolService.delete(t1.getId()), RecipeCatalogErrorCode.TOOL_IN_USE);
        verify(toolRepository, never()).delete(any());
    }

    @Test
    void GetAllIngredients_UTCID01() {
        when(ingredientRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(ingredients(3));
        assertThat(ingredientService.getAll(null, null, null, false, pageable).getContent()).hasSize(3);
    }

    @Test
    void GetAllIngredients_UTCID02() {
        when(ingredientRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("bột"), any())).thenReturn(ingredients(1));
        assertThat(ingredientService.getAll(null, "bột", null, false, pageable).getContent()).hasSize(1);
    }

    @Test
    void GetAllIngredients_UTCID03() {
        when(ingredientRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any(Pageable.class))).thenReturn(ingredients(3));
        assertThat(ingredientService.getAll(null, " ", null, false, pageable).getContent()).hasSize(3);
        verify(ingredientRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    @Test
    void GetAllIngredients_UTCID04() {
        when(ingredientRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("phô mai"), any())).thenReturn(ingredients(0));
        assertThat(ingredientService.getAll(null, "phô mai", null, false, pageable).getContent()).isEmpty();
    }

    @Test
    void GetIngredientById_UTCID01() {
        assertThat(ingredientService.getById(i1.getId()).getAliases()).hasSize(2);
    }

    @Test
    void GetIngredientById_UTCID02() {
        assertThat(ingredientService.getById(i2.getId()).getAliases()).isEmpty();
    }

    @Test
    void GetIngredientById_UTCID03() {
        assertCode(() -> ingredientService.getById(UUID.randomUUID()), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    private IngredientRequest ingredient(String name, List<SaveIngredientAliasRequest> aliases) {
        return new IngredientRequest(name, aliases, null);
    }

    @Test
    void CreateIngredient_UTCID01() {
        when(aliasRepository.findAllByIngredient_IdOrderByAliasAsc(any())).thenAnswer(inv -> List.of(
                alias(Ingredient.builder().id(inv.getArgument(0)).build(), "almond flour", "almond flour")));
        IngredientResponse response = ingredientService.create(ingredient("Bột hạnh nhân", List.of(new SaveIngredientAliasRequest("almond flour", "en"))));
        assertThat(response.getName()).isEqualTo("Bột hạnh nhân");
        assertThat(response.getAliases()).extracting(a -> a.alias()).containsExactly("almond flour");
        verify(aliasRepository).saveAndFlush(any());
    }

    @Test
    void CreateIngredient_UTCID02() {
        IngredientResponse response = ingredientService.create(ingredient("Đường nâu", null));
        assertThat(response.getName()).isEqualTo("Đường nâu");
        assertThat(response.getAliases()).isEmpty();
    }

    @Test
    void CreateIngredient_UTCID03() {
        String name = "B".repeat(150);
        IngredientResponse response = ingredientService.create(ingredient(name, null));
        assertThat(response.getName()).hasSize(150);
        assertThat(response.getAliases()).isEmpty();
    }

    @Test
    void CreateIngredient_UTCID04() {
        assertCode(() -> ingredientService.create(ingredient("B".repeat(151), null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateIngredient_UTCID05() {
        assertCode(() -> ingredientService.create(ingredient("!!!", null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateIngredient_UTCID06() {
        assertCode(() -> ingredientService.create(ingredient("BỘT MÌ", null)), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateIngredient_sameNameWithoutDiacritics_shouldCreateNewIngredient() {
        IngredientResponse response = ingredientService.create(ingredient("bot mi", null));
        assertThat(response.getName()).isEqualTo("bot mi");
        verify(ingredientRepository).saveAndFlush(any());
    }

    @Test
    void CreateIngredient_UTCID07() {
        assertCode(() -> ingredientService.create(ingredient("Flour", null)), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateIngredient_UTCID08() {
        assertCode(() -> ingredientService.create(ingredient(null, null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void UpdateIngredient_UTCID01() {
        IngredientResponse response = ingredientService.update(i1.getId(), ingredient("Bột mì đa dụng", null));
        assertThat(response.getName()).isEqualTo("Bột mì đa dụng");
        assertThat(response.getAliases()).hasSize(2);
    }

    @Test
    void UpdateIngredient_UTCID02() {
        assertThat(ingredientService.update(i1.getId(), ingredient("Flour", null)).getName()).isEqualTo("Flour");
    }

    @Test
    void UpdateIngredient_UTCID03() {
        assertCode(() -> ingredientService.update(i1.getId(), ingredient("đường", null)), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        assertThat(i1.getName()).isEqualTo("Bột mì");
    }

    @Test
    void UpdateIngredient_UTCID04() {
        assertCode(() -> ingredientService.update(i1.getId(), ingredient("", null)), IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        assertThat(i1.getName()).isEqualTo("Bột mì");
    }

    @Test
    void UpdateIngredient_UTCID05() {
        assertCode(() -> ingredientService.update(UUID.randomUUID(), ingredient("X", null)), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    @Test
    void DeleteIngredient_UTCID01() {
        ingredientService.delete(i1.getId());
        verify(ingredientRepository).delete(i1);
    }

    @Test
    void DeleteIngredient_UTCID02() {
        assertCode(() -> ingredientService.delete(UUID.randomUUID()), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
        verify(ingredientRepository, never()).delete(any());
    }

    @Test
    void DeleteIngredient_UTCID03() {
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

    @Test
    void CreateIngredient_UTCID09() {
        when(ingredientAllergenService.getByIngredientId(any())).thenReturn(List.of(gluten, milk));

        IngredientResponse response = ingredientService.create(ingredientWithAllergens("Bánh quy bơ", Set.of(gluten.id(), milk.id())));

        verify(ingredientAllergenService).replace(response.getId(), Set.of(gluten.id(), milk.id()));
        assertThat(response.getAllergens()).containsExactly(gluten, milk);
    }

    @Test
    void CreateIngredient_UTCID10() {
        doThrow(new AppException(AllergenErrorCode.INVALID_ALLERGEN_SELECTION))
                .when(ingredientAllergenService).replace(any(), any());

        assertCode(() -> ingredientService.create(ingredientWithAllergens("Bánh quy bơ", Set.of(UUID.randomUUID()))),
                AllergenErrorCode.INVALID_ALLERGEN_SELECTION);
    }

    @Test
    void UpdateIngredient_UTCID06() {
        when(ingredientAllergenService.getByIngredientId(i1.getId())).thenReturn(List.of(gluten));

        IngredientResponse response = ingredientService.update(i1.getId(), ingredientWithAllergens("Bột mì", null));

        verify(ingredientAllergenService, never()).replace(any(), any());
        assertThat(response.getAllergens()).containsExactly(gluten);
    }

    @Test
    void UpdateIngredient_UTCID07() {
        ingredientService.update(i1.getId(), ingredientWithAllergens("Bột mì", Set.of()));

        verify(ingredientAllergenService).replace(i1.getId(), Set.of());
    }

    @Test
    void DeleteIngredient_UTCID04() {
        ingredientService.delete(i2.getId());

        var order = inOrder(ingredientAllergenService, ingredientRepository);
        order.verify(ingredientAllergenService).removeAll(i2.getId());
        order.verify(ingredientRepository).delete(i2);
    }

    @Test
    void GetAllIngredients_UTCID05() {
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

    @Test
    void GetAllIngredients_UTCID06() {
        when(ingredientRepository.findByStatusWithoutAllergens(eq(CatalogStatus.PUBLISHED), eq("%"), any())).thenReturn(ingredients(3));

        assertThat(ingredientService.getAll(null, null, gluten.id(), true, pageable).getContent()).hasSize(3);
        verify(ingredientRepository, never()).findByStatusAndAllergen(any(), any(), any(), any());
    }

    private IngredientRequest ingredientWithVegetarian(String name, VegetarianStatus status) {
        return new IngredientRequest(name, null, null, status);
    }

    @Test
    void CreateIngredient_UTCID11() {
        IngredientResponse tagged = ingredientService.create(ingredientWithVegetarian("Gelatin", VegetarianStatus.NON_VEGETARIAN));
        IngredientResponse untagged = ingredientService.create(ingredientWithVegetarian("Vani", null));

        assertThat(tagged.getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
        assertThat(untagged.getVegetarianStatus()).isEqualTo(VegetarianStatus.UNKNOWN);
    }

    @Test
    void UpdateIngredient_UTCID08() {
        i1.setVegetarianStatus(VegetarianStatus.VEGETARIAN);

        // null keeps the tag; a value replaces it.
        assertThat(ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", null)).getVegetarianStatus())
                .isEqualTo(VegetarianStatus.VEGETARIAN);
        assertThat(ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", VegetarianStatus.NON_VEGETARIAN))
                .getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
        assertThat(i1.getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
    }

    @Test
    void GetAllIngredients_UTCID07() {
        when(ingredientRepository.findByStatusAndVegetarianStatus(eq(CatalogStatus.PUBLISHED), eq("%bột%"),
                eq(VegetarianStatus.UNKNOWN), any())).thenReturn(ingredients(2));

        assertThat(ingredientService.getAll(null, "Bột", null, false, VegetarianStatus.UNKNOWN, pageable).getContent())
                .hasSize(2);
        verify(ingredientRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    @Test
    void GetAllIngredients_UTCID08() {
        when(ingredientRepository.findByStatusWithoutAllergens(eq(CatalogStatus.PUBLISHED), eq("%"), any())).thenReturn(ingredients(1));

        // missingAllergenInfo wins over the vegetarian filter.
        assertThat(ingredientService.getAll(null, null, null, true, VegetarianStatus.UNKNOWN, pageable).getContent()).hasSize(1);
        verify(ingredientRepository, never()).findByStatusAndVegetarianStatus(any(), any(), any(), any());
    }

    @Test
    void CreateIngredient_UTCID14() {
        // A brand-new ingredient is in no recipe yet: recommendations are left alone.
        ingredientService.create(ingredientWithVegetarian("Bột hạnh nhân", VegetarianStatus.VEGETARIAN));
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // The event names the ingredient; the recommender checks whether a published recipe uses it.
    private void verifyEventFor(Ingredient ingredient) {
        verify(eventPublisher).publishEvent(new RecommendationDataChangedEvent(ingredient.getId()));
    }

    @Test
    void UpdateIngredient_UTCID09() {
        // Its vegetarian tag changed: the recommender is told which ingredient (after the commit).
        i1.setVegetarianStatus(VegetarianStatus.VEGETARIAN);
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", VegetarianStatus.NON_VEGETARIAN));
        verifyEventFor(i1);
    }

    @Test
    void UpdateIngredient_UTCID10() {
        // Staff saves the form unchanged: same name, tag and allergens, nothing to tell.
        i1.setVegetarianStatus(VegetarianStatus.VEGETARIAN);
        when(ingredientAllergenService.getByIngredientId(i1.getId())).thenReturn(List.of(gluten));
        ingredientService.update(i1.getId(), new IngredientRequest("Bột mì", null, Set.of(gluten.id()), VegetarianStatus.VEGETARIAN));
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void UpdateIngredient_UTCID11() {
        // The tag sent is the one it already has: nothing to tell.
        i1.setVegetarianStatus(VegetarianStatus.NON_VEGETARIAN);
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", VegetarianStatus.NON_VEGETARIAN));
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void UpdateIngredient_UTCID12() {
        // Allergens count too: a different set is told, and the replace still runs.
        when(ingredientAllergenService.getByIngredientId(i1.getId())).thenReturn(List.of(gluten));
        ingredientService.update(i1.getId(), ingredientWithAllergens("Bột mì", Set.of(gluten.id(), milk.id())));
        verify(ingredientAllergenService).replace(i1.getId(), Set.of(gluten.id(), milk.id()));
        verifyEventFor(i1);
    }

    @Test
    void UpdateIngredient_UTCID13() {
        // Only the name changed: the recommender shows ingredient names, so it is told.
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì đa dụng", null));
        verifyEventFor(i1);
    }

    @Test
    void UpdateIngredient_UTCID14() {
        // Tag and allergens not sent (both kept) and the same name: nothing to tell, allergens untouched.
        ingredientService.update(i1.getId(), ingredientWithVegetarian("Bột mì", null));
        verify(ingredientAllergenService, never()).replace(any(), any());
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }
}
