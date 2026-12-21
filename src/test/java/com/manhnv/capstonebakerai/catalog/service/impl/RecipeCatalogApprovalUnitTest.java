package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.catalog.service.CatalogUsageCounter;
import com.manhnv.capstonebakerai.recipe.service.impl.RecipeCatalogUsageCounter;
import com.manhnv.capstonebakerai.allergen.service.IngredientAllergenService;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.ToolResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.exception.IngredientAliasErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientAliasService;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitAliasResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.MeasurementUnitRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.SaveMeasurementUnitAliasRequest;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnitAlias;
import com.manhnv.capstonebakerai.catalog.exception.MeasurementUnitErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.catalog.service.MeasurementUnitAliasService;
import com.manhnv.capstonebakerai.catalog.service.MeasurementUnitService;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeCatalogApprovalUnitTest {

    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final IngredientAliasRepository ingredientAliasRepository = mock(IngredientAliasRepository.class);
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final MeasurementUnitAliasRepository unitAliasRepository = mock(MeasurementUnitAliasRepository.class);
    private final IngredientNormalizer normalizer = new IngredientNormalizer();
    private final IngredientAllergenService ingredientAllergenService = mock(IngredientAllergenService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private final CatalogUsageCounter usageCounter = new RecipeCatalogUsageCounter(recipeIngredientRepository, recipeToolRepository);

    private final IngredientServiceImpl ingredientService = new IngredientServiceImpl(ingredientRepository, usageCounter,
            new IngredientAliasServiceImpl(ingredientAliasRepository, ingredientRepository, normalizer), normalizer,
            ingredientAllergenService, eventPublisher);
    private final ToolServiceImpl toolService = new ToolServiceImpl(toolRepository, usageCounter, normalizer);
    private final MeasurementUnitAliasService unitAliasService = new MeasurementUnitAliasServiceImpl(unitAliasRepository, unitRepository, normalizer);
    private final MeasurementUnitService unitService = new MeasurementUnitServiceImpl(unitRepository, unitAliasService,
            usageCounter, normalizer);
    private final CatalogItemResolver resolver = new CatalogItemResolver(ingredientRepository, toolRepository, unitRepository,
            unitAliasRepository, normalizer);

    private final Pageable pageable = PageRequest.of(0, 10);
    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").status(CatalogStatus.PUBLISHED).build();
    private final Ingredient matcha = Ingredient.builder().id(UUID.randomUUID()).name("Bột trà xanh").status(CatalogStatus.AI_GENERATED).build();
    private final Tool bowl = Tool.builder().id(UUID.randomUUID()).name("Tô trộn").status(CatalogStatus.PUBLISHED).build();
    private final Tool sieve = Tool.builder().id(UUID.randomUUID()).name("Rây lọc").status(CatalogStatus.AI_GENERATED).build();
    private final MeasurementUnit gram = MeasurementUnit.builder().id(UUID.randomUUID()).name("g").status(CatalogStatus.PUBLISHED).build();
    private final MeasurementUnit cup = MeasurementUnit.builder().id(UUID.randomUUID()).name("cốc").status(CatalogStatus.AI_GENERATED).build();
    private final Map<UUID, MeasurementUnitAlias> unitAliases = new HashMap<>();

    @BeforeEach
    void setUp() {
        TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER");
        for (Ingredient i : List.of(flour, matcha)) when(ingredientRepository.findById(i.getId())).thenReturn(Optional.of(i));
        for (Tool t : List.of(bowl, sieve)) when(toolRepository.findById(t.getId())).thenReturn(Optional.of(t));
        for (MeasurementUnit u : List.of(gram, cup)) when(unitRepository.findById(u.getId())).thenReturn(Optional.of(u));
        when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, matcha));
        when(toolRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(bowl, sieve));
        when(unitRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(gram, cup));
        when(ingredientRepository.saveAndFlush(any())).thenAnswer(inv -> withId(inv.getArgument(0)));
        when(toolRepository.saveAndFlush(any())).thenAnswer(inv -> withId(inv.getArgument(0)));
        when(unitRepository.saveAndFlush(any())).thenAnswer(inv -> savedUnit(inv.getArgument(0)));
        when(unitAliasRepository.saveAndFlush(any())).thenAnswer(inv -> {
            MeasurementUnitAlias alias = inv.getArgument(0);
            if (alias.getId() == null) alias.setId(UUID.randomUUID());
            unitAliases.put(alias.getId(), alias);
            return alias;
        });
        when(unitAliasRepository.findAllByUnit_IdOrderByAliasAsc(any())).thenAnswer(inv -> unitAliases.values().stream()
                .filter(a -> a.getUnit().getId().equals(inv.getArgument(0))).toList());
        when(recipeIngredientRepository.countByUnitIds(anyCollection())).thenReturn(List.of());
        when(recipeIngredientRepository.countByIngredientIds(anyCollection())).thenReturn(List.of());
        when(recipeToolRepository.countByToolIds(anyCollection())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private static Object withId(Object entity) {
        if (entity instanceof Ingredient i && i.getId() == null) i.setId(UUID.randomUUID());
        if (entity instanceof Tool t && t.getId() == null) t.setId(UUID.randomUUID());
        if (entity instanceof MeasurementUnit u && u.getId() == null) u.setId(UUID.randomUUID());
        return entity;
    }

    private Object savedUnit(MeasurementUnit unit) {
        withId(unit);
        when(unitRepository.findById(unit.getId())).thenReturn(Optional.of(unit));
        return unit;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private static void assertNames(ThrowingCallable call, ErrorCode code, String... names) {
        assertThatThrownBy(call).isInstanceOf(AppException.class).satisfies(e -> {
            assertThat(((AppException) e).getErrorCode()).isEqualTo(code);
            assertThat(((AppException) e).getData()).isEqualTo(Map.of("names", List.of(names)));
        });
    }

    private static List<Object[]> usage(UUID id, long total) {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{id, total});
        return rows;
    }

    private MeasurementUnitAlias unitAlias(MeasurementUnit unit, String alias) {
        MeasurementUnitAlias entity = new MeasurementUnitAlias();
        entity.setId(UUID.randomUUID());
        entity.setUnit(unit);
        entity.setAlias(alias);
        entity.setNormalizedAlias(normalizer.canonical(alias));
        unitAliases.put(entity.getId(), entity);
        when(unitAliasRepository.findByIdAndUnit_Id(entity.getId(), unit.getId())).thenReturn(Optional.of(entity));
        when(unitAliasRepository.findByNormalizedAlias(entity.getNormalizedAlias())).thenReturn(Optional.of(entity));
        return entity;
    }

    // UTCID05
    @Test
    void getAllIngredients_aiGeneratedStatusAsStaff_shouldReturnAiGeneratedIngredients() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        when(ingredientRepository.findByStatus(eq(CatalogStatus.AI_GENERATED), any())).thenReturn(new PageImpl<>(List.of(matcha), pageable, 1));
        assertThat(ingredientService.getAll(CatalogStatus.AI_GENERATED, null, null, false, pageable).getContent())
                .extracting(IngredientResponse::getStatus).containsExactly(CatalogStatus.AI_GENERATED);
    }

    // UTCID06
    @Test
    void getAllIngredients_aiGeneratedStatusAsGuest_shouldThrowStatusForbidden() {
        assertCode(() -> ingredientService.getAll(CatalogStatus.AI_GENERATED, null, null, false, pageable), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
        verify(ingredientRepository, never()).findByStatus(any(), any());
    }

    // UTCID07
    @Test
    void getAllIngredients_publishedIngredients_shouldIncludeUsageCount() {
        when(ingredientRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(flour), pageable, 1));
        when(recipeIngredientRepository.countByIngredientIds(anyCollection())).thenReturn(usage(flour.getId(), 7));
        PageResponse<IngredientResponse> result = ingredientService.getAll(null, null, null, false, pageable);
        assertThat(result.getContent().get(0).getUsageCount()).isEqualTo(7);
        assertThat(result.isHasNext()).isFalse();
    }

    // UTCID05
    @Test
    void getAllTools_aiGeneratedStatusAsManager_shouldReturnAiGeneratedTools() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(toolRepository.findByStatus(eq(CatalogStatus.AI_GENERATED), any())).thenReturn(new PageImpl<>(List.of(sieve), pageable, 1));
        assertThat(toolService.getAll(CatalogStatus.AI_GENERATED, null, pageable).getContent())
                .extracting(ToolResponse::getStatus).containsExactly(CatalogStatus.AI_GENERATED);
    }

    // UTCID06
    @Test
    void getAllTools_aiGeneratedStatusAsGuest_shouldThrowStatusForbidden() {
        assertCode(() -> toolService.getAll(CatalogStatus.AI_GENERATED, null, pageable), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
        verify(toolRepository, never()).findByStatus(any(), any());
    }

    // UTCID07
    @Test
    void getAllTools_publishedTools_shouldIncludeUsageCount() {
        when(toolRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(bowl), pageable, 1));
        when(recipeToolRepository.countByToolIds(anyCollection())).thenReturn(usage(bowl.getId(), 3));
        assertThat(toolService.getAll(null, null, pageable).getContent().get(0).getUsageCount()).isEqualTo(3);
    }

    // UTCID04
    @Test
    void getIngredientById_aiGeneratedIngredientAsGuest_shouldThrowStatusForbidden() {
        assertCode(() -> ingredientService.getById(matcha.getId()), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    // UTCID05
    @Test
    void getIngredientById_aiGeneratedIngredientAsAdmin_shouldReturnIt() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        assertThat(ingredientService.getById(matcha.getId()).getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    // UTCID03
    @Test
    void getToolById_aiGeneratedToolAsGuest_shouldThrowStatusForbidden() {
        assertCode(() -> toolService.getById(sieve.getId()), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    // UTCID04
    @Test
    void getToolById_aiGeneratedToolAsStaff_shouldReturnIt() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        assertThat(toolService.getById(sieve.getId()).getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    // UTCID09
    @Test
    void createIngredient_nameOfAiGeneratedIngredient_shouldPublishThatIngredient() {
        IngredientResponse response = ingredientService.create(new IngredientRequest("BỘT TRÀ XANH", null, null));
        assertThat(response.getId()).isEqualTo(matcha.getId());
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(matcha.getName()).isEqualTo("BỘT TRÀ XANH");
    }

    // UTCID07
    @Test
    void createTool_nameOfAiGeneratedTool_shouldPublishThatTool() {
        ToolResponse response = toolService.create(new ToolRequest("RÂY LỌC"));
        assertThat(response.getId()).isEqualTo(sieve.getId());
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    // UTCID01
    @Test
    void approveIngredient_noNewName_shouldPublishWithCurrentName() {
        IngredientResponse response = ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest(null));
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getName()).isEqualTo("Bột trà xanh");
    }

    // UTCID02
    @Test
    void approveIngredient_newNameWithSpaces_shouldPublishWithTrimmedName() {
        IngredientResponse response = ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("  Bột matcha  "));
        assertThat(response.getName()).isEqualTo("Bột matcha");
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    // UTCID03
    @Test
    void approveIngredient_blankNewName_shouldKeepCurrentName() {
        assertThat(ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("   ")).getName()).isEqualTo("Bột trà xanh");
    }

    // UTCID04
    @Test
    void approveIngredient_nullRequest_shouldPublish() {
        assertThat(ingredientService.approve(matcha.getId(), null).getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    // UTCID05
    @Test
    void approveIngredient_alreadyPublished_shouldThrowAlreadyPublished() {
        assertCode(() -> ingredientService.approve(flour.getId(), null), RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    // UTCID06
    @Test
    void approveIngredient_unknownId_shouldThrowIngredientNotFound() {
        assertCode(() -> ingredientService.approve(UUID.randomUUID(), null), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    // UTCID07
    @Test
    void approveIngredient_nameOfAnotherIngredient_shouldThrowNameAlreadyInUse() {
        assertNames(() -> ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("bột mì")),
                IngredientAliasErrorCode.NAME_ALREADY_IN_USE, "bột mì");
        assertThat(matcha.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    // UTCID01
    @Test
    void approveTool_noNewName_shouldPublishWithCurrentName() {
        ToolResponse response = toolService.approve(sieve.getId(), null);
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getName()).isEqualTo("Rây lọc");
    }

    // UTCID02
    @Test
    void approveTool_newNameWithSpaces_shouldPublishWithTrimmedName() {
        assertThat(toolService.approve(sieve.getId(), new ApproveCatalogItemRequest(" Rây bột ")).getName()).isEqualTo("Rây bột");
    }

    // UTCID03
    @Test
    void approveTool_alreadyPublished_shouldThrowAlreadyPublished() {
        assertCode(() -> toolService.approve(bowl.getId(), null), RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    // UTCID04
    @Test
    void approveTool_unknownId_shouldThrowToolNotFound() {
        assertCode(() -> toolService.approve(UUID.randomUUID(), null), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    // UTCID05
    @Test
    void approveTool_nameOfAnotherTool_shouldThrowNameAlreadyExists() {
        when(toolRepository.existsByNormalizedNameAndIdNot("Tô trộn", sieve.getId())).thenReturn(true);
        assertCode(() -> toolService.approve(sieve.getId(), new ApproveCatalogItemRequest("Tô trộn")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
        assertThat(sieve.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    // UTCID06
    @Test
    void approveTool_uniqueConstraintViolatedOnSave_shouldThrowNameAlreadyExists() {
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("duplicate")).when(toolRepository).saveAndFlush(any());
        assertCode(() -> toolService.approve(sieve.getId(), new ApproveCatalogItemRequest("Rây inox")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
    }

    // UTCID01
    @Test
    void getAllMeasurementUnits_noKeyword_shouldReturnPublishedUnitsWithUsageCount() {
        when(unitRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(gram), pageable, 1));
        when(recipeIngredientRepository.countByUnitIds(anyCollection())).thenReturn(usage(gram.getId(), 12));
        PageResponse<MeasurementUnitResponse> result = unitService.getAll(null, null, pageable);
        assertThat(result.getContent()).extracting(MeasurementUnitResponse::getName).containsExactly("g");
        assertThat(result.getContent().get(0).getUsageCount()).isEqualTo(12);
    }

    // UTCID02
    @Test
    void getAllMeasurementUnits_keywordWithSpaces_shouldSearchByTrimmedKeyword() {
        when(unitRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("gam"), any()))
                .thenReturn(new PageImpl<>(List.of(gram), pageable, 1));
        assertThat(unitService.getAll(null, "  gam ", pageable).getContent()).hasSize(1);
    }

    // UTCID03
    @Test
    void getAllMeasurementUnits_blankKeyword_shouldReturnAllWithoutSearching() {
        when(unitRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(gram), pageable, 1));
        assertThat(unitService.getAll(null, "  ", pageable).getContent()).hasSize(1);
        verify(unitRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    // UTCID04
    @Test
    void getAllMeasurementUnits_aiGeneratedStatusAsAdmin_shouldReturnAiGeneratedUnits() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        when(unitRepository.findByStatus(eq(CatalogStatus.AI_GENERATED), any())).thenReturn(new PageImpl<>(List.of(cup), pageable, 1));
        assertThat(unitService.getAll(CatalogStatus.AI_GENERATED, null, pageable).getContent())
                .extracting(MeasurementUnitResponse::getStatus).containsExactly(CatalogStatus.AI_GENERATED);
    }

    // UTCID05
    @Test
    void getAllMeasurementUnits_aiGeneratedStatusAsGuest_shouldThrowStatusForbidden() {
        assertCode(() -> unitService.getAll(CatalogStatus.AI_GENERATED, null, pageable), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    // UTCID01
    @Test
    void getMeasurementUnitById_publishedUnit_shouldReturnAliasesAndUsageCount() {
        unitAlias(gram, "gam");
        MeasurementUnitResponse response = unitService.getById(gram.getId());
        assertThat(response.getName()).isEqualTo("g");
        assertThat(response.getAliases()).extracting(MeasurementUnitAliasResponse::alias).containsExactly("gam");
        assertThat(response.getUsageCount()).isZero();
    }

    // UTCID02
    @Test
    void getMeasurementUnitById_unknownId_shouldThrowUnitNotFound() {
        assertCode(() -> unitService.getById(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID03
    @Test
    void getMeasurementUnitById_aiGeneratedUnitAsGuest_shouldThrowStatusForbidden() {
        assertCode(() -> unitService.getById(cup.getId()), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    // UTCID04
    @Test
    void getMeasurementUnitById_aiGeneratedUnitAsStaff_shouldReturnIt() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        assertThat(unitService.getById(cup.getId()).getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    private static MeasurementUnitRequest unitRequest(String name, List<SaveMeasurementUnitAliasRequest> aliases) {
        return new MeasurementUnitRequest(name, aliases);
    }

    // UTCID01
    @Test
    void createMeasurementUnit_withAlias_shouldCreatePublishedUnitWithAlias() {
        MeasurementUnitResponse response = unitService.create(unitRequest("ml", List.of(new SaveMeasurementUnitAliasRequest("mililit"))));
        assertThat(response.getName()).isEqualTo("ml");
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getAliases()).extracting(MeasurementUnitAliasResponse::alias).containsExactly("mililit");
    }

    // UTCID02
    @Test
    void createMeasurementUnit_nameWithSpacesAndNoAliases_shouldTrimName() {
        MeasurementUnitResponse response = unitService.create(unitRequest("  muỗng canh ", null));
        assertThat(response.getName()).isEqualTo("muỗng canh");
        assertThat(response.getAliases()).isEmpty();
    }

    // UTCID03
    @Test
    void createMeasurementUnit_nameOfAiGeneratedUnit_shouldPublishThatUnit() {
        MeasurementUnitResponse response = unitService.create(unitRequest("CỐC", null));
        assertThat(response.getId()).isEqualTo(cup.getId());
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    // UTCID04
    @Test
    void createMeasurementUnit_nameOf50Characters_shouldBeAccepted() {
        assertThat(unitService.create(unitRequest("u".repeat(50), null)).getName()).hasSize(50);
    }

    // UTCID05
    @Test
    void createMeasurementUnit_nameOf51Characters_shouldThrowInvalidUnitName() {
        assertCode(() -> unitService.create(unitRequest("u".repeat(51), null)), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
        verify(unitRepository, never()).saveAndFlush(any());
    }

    // UTCID06
    @Test
    void createMeasurementUnit_existingNameInUppercase_shouldThrowNameAlreadyInUse() {
        assertNames(() -> unitService.create(unitRequest("G", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE, "G");
        verify(unitRepository, never()).saveAndFlush(any());
    }

    // UTCID07
    @Test
    void createMeasurementUnit_aliasOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        unitAlias(gram, "gam");
        assertNames(() -> unitService.create(unitRequest("Gam", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE, "Gam");
        verify(unitRepository, never()).saveAndFlush(any());
    }

    // UTCID08
    @Test
    void createMeasurementUnit_sameAliasTwice_shouldThrowDuplicateNamesInRequest() {
        assertNames(() -> unitService.create(unitRequest("ml", List.of(new SaveMeasurementUnitAliasRequest("mili"),
                new SaveMeasurementUnitAliasRequest("MILI")))), MeasurementUnitErrorCode.DUPLICATE_NAMES_IN_REQUEST, "MILI");
    }

    // UTCID01
    @Test
    void updateMeasurementUnit_newName_shouldRenameUnit() {
        assertThat(unitService.update(gram.getId(), unitRequest("gram", null)).getName()).isEqualTo("gram");
    }

    // UTCID02
    @Test
    void updateMeasurementUnit_sameName_shouldKeepName() {
        assertThat(unitService.update(gram.getId(), unitRequest("g", null)).getName()).isEqualTo("g");
    }

    // UTCID03
    @Test
    void updateMeasurementUnit_nameOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        when(unitRepository.existsByNormalizedNameAndIdNot("cốc", gram.getId())).thenReturn(true);
        assertCode(() -> unitService.update(gram.getId(), unitRequest("cốc", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        assertThat(gram.getName()).isEqualTo("g");
    }

    // UTCID04
    @Test
    void updateMeasurementUnit_emptyName_shouldThrowInvalidUnitName() {
        assertCode(() -> unitService.update(gram.getId(), unitRequest("", null)), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    // UTCID05
    @Test
    void updateMeasurementUnit_unknownId_shouldThrowUnitNotFound() {
        assertCode(() -> unitService.update(UUID.randomUUID(), unitRequest("kg", null)), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID06
    @Test
    void updateMeasurementUnit_uniqueConstraintViolatedOnSave_shouldThrowNameAlreadyInUse() {
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("duplicate")).when(unitRepository).saveAndFlush(any());
        assertCode(() -> unitService.update(gram.getId(), unitRequest("gram", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    // UTCID01
    @Test
    void approveMeasurementUnit_noNewName_shouldPublishWithCurrentName() {
        MeasurementUnitResponse response = unitService.approve(cup.getId(), null);
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getName()).isEqualTo("cốc");
    }

    // UTCID02
    @Test
    void approveMeasurementUnit_newNameWithSpaces_shouldPublishWithTrimmedName() {
        assertThat(unitService.approve(cup.getId(), new ApproveCatalogItemRequest(" chén ")).getName()).isEqualTo("chén");
    }

    // UTCID03
    @Test
    void approveMeasurementUnit_alreadyPublished_shouldThrowAlreadyPublished() {
        assertCode(() -> unitService.approve(gram.getId(), null), RecipeCatalogErrorCode.ALREADY_PUBLISHED);
    }

    // UTCID04
    @Test
    void approveMeasurementUnit_unknownId_shouldThrowUnitNotFound() {
        assertCode(() -> unitService.approve(UUID.randomUUID(), null), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID05
    @Test
    void approveMeasurementUnit_nameOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        assertCode(() -> unitService.approve(cup.getId(), new ApproveCatalogItemRequest("G")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        assertThat(cup.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    // UTCID01
    @Test
    void deleteMeasurementUnit_unusedUnit_shouldDeleteIt() {
        unitService.delete(cup.getId());
        verify(unitRepository).delete(cup);
    }

    // UTCID02
    @Test
    void deleteMeasurementUnit_usedByRecipes_shouldThrowUnitInUse() {
        when(recipeIngredientRepository.countByUnitIds(List.of(gram.getId()))).thenReturn(usage(gram.getId(), 2));
        assertCode(() -> unitService.delete(gram.getId()), MeasurementUnitErrorCode.UNIT_IN_USE);
        verify(unitRepository, never()).delete(any());
    }

    // UTCID03
    @Test
    void deleteMeasurementUnit_unknownId_shouldThrowUnitNotFound() {
        assertCode(() -> unitService.delete(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
        verify(unitRepository, never()).delete(any());
    }

    // UTCID01
    @Test
    void getMeasurementUnitAliases_unitWithAliases_shouldReturnThem() {
        unitAlias(gram, "gam");
        unitAlias(gram, "gram");
        assertThat(unitAliasService.getAliases(gram.getId())).hasSize(2);
    }

    // UTCID02
    @Test
    void getMeasurementUnitAliases_unitWithoutAliases_shouldReturnEmptyList() {
        assertThat(unitAliasService.getAliases(cup.getId())).isEmpty();
    }

    // UTCID03
    @Test
    void getMeasurementUnitAliases_unknownUnit_shouldThrowUnitNotFound() {
        assertCode(() -> unitAliasService.getAliases(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID01
    @Test
    void addMeasurementUnitAlias_newAlias_shouldTrimAndNormalize() {
        MeasurementUnitAliasResponse response = unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("  Gam "));
        assertThat(response.alias()).isEqualTo("Gam");
        assertThat(response.normalizedAlias()).isEqualTo("gam");
        assertThat(response.unitId()).isEqualTo(gram.getId());
    }

    // UTCID02
    @Test
    void addMeasurementUnitAlias_existingAliasInUppercase_shouldThrowAliasAlreadyExists() {
        unitAlias(gram, "gam");
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("GAM")), MeasurementUnitErrorCode.ALIAS_ALREADY_EXISTS);
    }

    // UTCID03
    @Test
    void addMeasurementUnitAlias_aliasOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        unitAlias(cup, "chén");
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("chén")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    // UTCID04
    @Test
    void addMeasurementUnitAlias_nameOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("CỐC")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    // UTCID05
    @Test
    void addMeasurementUnitAlias_unknownUnit_shouldThrowUnitNotFound() {
        assertCode(() -> unitAliasService.add(UUID.randomUUID(), new SaveMeasurementUnitAliasRequest("gam")), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID06
    @Test
    void addMeasurementUnitAlias_onlySymbols_shouldThrowInvalidUnitName() {
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("***")), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    // UTCID01
    @Test
    void updateMeasurementUnitAlias_newName_shouldRenameAlias() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        assertThat(unitAliasService.update(gram.getId(), alias.getId(), new SaveMeasurementUnitAliasRequest("gờ ram")).alias()).isEqualTo("gờ ram");
    }

    // UTCID02
    @Test
    void updateMeasurementUnitAlias_sameNameDifferentCase_shouldBeAllowed() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        assertThat(unitAliasService.update(gram.getId(), alias.getId(), new SaveMeasurementUnitAliasRequest("GAM")).alias()).isEqualTo("GAM");
    }

    // UTCID03
    @Test
    void updateMeasurementUnitAlias_unknownAlias_shouldThrowAliasNotFound() {
        assertCode(() -> unitAliasService.update(gram.getId(), UUID.randomUUID(), new SaveMeasurementUnitAliasRequest("gam")),
                MeasurementUnitErrorCode.ALIAS_NOT_FOUND);
    }

    // UTCID04
    @Test
    void updateMeasurementUnitAlias_aliasOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        unitAlias(cup, "chén");
        assertCode(() -> unitAliasService.update(gram.getId(), alias.getId(), new SaveMeasurementUnitAliasRequest("chén")),
                MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        assertThat(alias.getAlias()).isEqualTo("gam");
    }

    // UTCID01
    @Test
    void deleteMeasurementUnitAlias_aliasOfUnit_shouldDeleteIt() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        unitAliasService.delete(gram.getId(), alias.getId());
        verify(unitAliasRepository).delete(alias);
    }

    // UTCID02
    @Test
    void deleteMeasurementUnitAlias_aliasOfAnotherUnit_shouldThrowAliasNotFound() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        assertCode(() -> unitAliasService.delete(cup.getId(), alias.getId()), MeasurementUnitErrorCode.ALIAS_NOT_FOUND);
        verify(unitAliasRepository, never()).delete(any());
    }

    // UTCID01
    @Test
    void requirePublishedIngredient_publishedIngredient_shouldReturnIt() {
        assertThat(resolver.requirePublishedIngredient(flour.getId())).isSameAs(flour);
    }

    // UTCID02
    @Test
    void requirePublishedIngredient_aiGeneratedIngredient_shouldThrowNotPublished() {
        assertThatThrownBy(() -> resolver.requirePublishedIngredient(matcha.getId())).isInstanceOf(AppException.class)
                .hasMessage("'Bột trà xanh' has not been approved yet")
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeCatalogErrorCode.NOT_PUBLISHED));
    }

    // UTCID03
    @Test
    void requirePublishedIngredient_unknownId_shouldThrowIngredientNotFound() {
        assertCode(() -> resolver.requirePublishedIngredient(UUID.randomUUID()), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    // UTCID01
    @Test
    void publishedUnitOrNull_publishedUnit_shouldReturnIt() {
        assertThat(resolver.publishedUnitOrNull(gram.getId())).isSameAs(gram);
    }

    // UTCID02
    @Test
    void publishedUnitOrNull_nullId_shouldReturnNullWithoutQuerying() {
        assertThat(resolver.publishedUnitOrNull(null)).isNull();
        verify(unitRepository, never()).findById(any());
    }

    // UTCID03
    @Test
    void publishedUnitOrNull_aiGeneratedUnit_shouldThrowNotPublished() {
        assertCode(() -> resolver.publishedUnitOrNull(cup.getId()), RecipeCatalogErrorCode.NOT_PUBLISHED);
    }

    // UTCID04
    @Test
    void publishedUnitOrNull_unknownId_shouldThrowUnitNotFound() {
        assertCode(() -> resolver.publishedUnitOrNull(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID01
    @Test
    void findOrCreateAiIngredient_newName_shouldInsertAiGeneratedIngredient() {
        when(ingredientRepository.findByNormalizedName("Bột hạnh nhân")).thenReturn(Optional.of(
                Ingredient.builder().id(UUID.randomUUID()).name("Bột hạnh nhân").status(CatalogStatus.AI_GENERATED).build()));
        Ingredient result = resolver.findOrCreateAiIngredient("  Bột hạnh nhân ");
        verify(ingredientRepository).insertAiGeneratedIfAbsent("Bột hạnh nhân");
        assertThat(result.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    // UTCID02
    @Test
    void findOrCreateAiIngredient_existingPublishedName_shouldReturnItUnchanged() {
        when(ingredientRepository.findByNormalizedName("Bột mì")).thenReturn(Optional.of(flour));
        assertThat(resolver.findOrCreateAiIngredient("Bột mì")).isSameAs(flour);
        assertThat(flour.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    // UTCID03
    @Test
    void findOrCreateAiIngredient_blankName_shouldThrowInvalidRequest() {
        assertCode(() -> resolver.findOrCreateAiIngredient("  "), CommonErrorCode.INVALID_REQUEST);
        verify(ingredientRepository, never()).insertAiGeneratedIfAbsent(any());
    }

    // UTCID04
    @Test
    void findOrCreateAiIngredient_rowNotFoundAfterInsert_shouldThrowCouldNotCreate() {
        assertThatThrownBy(() -> resolver.findOrCreateAiIngredient("Bơ")).isInstanceOf(AppException.class)
                .hasMessage("Could not create catalog item 'Bơ'");
    }

    // UTCID01
    @Test
    void findOrCreateAiUnit_nameWithSpaces_shouldInsertTrimmedName() {
        when(unitRepository.findByNormalizedName("muỗng")).thenReturn(Optional.of(cup));
        assertThat(resolver.findOrCreateAiUnit(" muỗng ")).isSameAs(cup);
        verify(unitRepository).insertAiGeneratedIfAbsent("muỗng");
    }

    // UTCID02
    @Test
    void findOrCreateAiUnit_nameLongerThan50Characters_shouldCutTo50() {
        String longName = "đơn vị " + "x".repeat(60);
        String expected = longName.substring(0, 50).trim();
        when(unitRepository.findByNormalizedName(expected)).thenReturn(Optional.of(cup));
        resolver.findOrCreateAiUnit(longName);
        verify(unitRepository).insertAiGeneratedIfAbsent(expected);
    }

    // UTCID03
    @Test
    void findOrCreateAiUnit_nullName_shouldThrowInvalidRequest() {
        assertCode(() -> resolver.findOrCreateAiUnit(null), CommonErrorCode.INVALID_REQUEST);
    }

    private Map<String, MeasurementUnit> index(boolean publishedOnly) {
        when(unitRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(gram));
        when(unitAliasRepository.findAll()).thenReturn(new ArrayList<>(unitAliases.values()));
        return resolver.unitIndex(publishedOnly);
    }

    // UTCID01
    @Test
    void resolveUnit_unitNameWithSpacesAndUppercase_shouldMatchByName() {
        assertThat(resolver.resolveUnit(" G ", index(true))).contains(gram);
    }

    // UTCID02
    @Test
    void resolveUnit_aliasOfPublishedUnit_shouldMatchByAlias() {
        unitAlias(gram, "gam");
        assertThat(resolver.resolveUnit("Gam", index(true))).contains(gram);
    }

    // UTCID03
    @Test
    void resolveUnit_aiGeneratedUnit_shouldMatchOnlyWhenNotPublishedOnly() {
        assertThat(resolver.resolveUnit("cốc", index(true))).isEmpty();
        assertThat(resolver.resolveUnit("cốc", index(false))).contains(cup);
    }

    // UTCID04
    @Test
    void resolveUnit_nullOrBlankName_shouldReturnEmpty() {
        Map<String, MeasurementUnit> idx = index(true);
        assertThat(resolver.resolveUnit(null, idx)).isEmpty();
        assertThat(resolver.resolveUnit("   ", idx)).isEmpty();
    }

    // UTCID05
    @Test
    void resolveUnit_unknownName_shouldReturnEmpty() {
        assertThat(resolver.resolveUnit("kg", index(true))).isEmpty();
    }

    // UTCID06
    @Test
    void resolveUnit_aliasOfAiGeneratedUnit_shouldBeLeftOutOfPublishedIndex() {
        unitAlias(cup, "chén");
        Map<String, MeasurementUnit> idx = index(true);
        assertThat(resolver.resolveUnit("chén", idx)).isEmpty();
        assertThat(idx).doesNotContainKey("chén");
        assertThat(idx.values()).allSatisfy(u -> assertThat(u.getStatus()).isEqualTo(CatalogStatus.PUBLISHED));
        assertThat((Collection<MeasurementUnit>) idx.values()).contains(gram);
    }

    // UTCID12
    @Test
    void createIngredient_nameOfAiGeneratedIngredientWithTag_shouldReuseItAndSetTag() {
        // Staff create the name of an AI-generated ingredient: it is reused and gets the tag sent.
        IngredientResponse response = ingredientService.create(
                new IngredientRequest("Bột trà xanh", null, null, VegetarianStatus.VEGETARIAN));
        assertThat(response.getId()).isEqualTo(matcha.getId());
        assertThat(response.getVegetarianStatus()).isEqualTo(VegetarianStatus.VEGETARIAN);
    }

    // UTCID13
    @Test
    void createIngredient_nameOfAiGeneratedIngredientWithoutTag_shouldKeepItsTag() {
        // Without a tag the reused ingredient keeps the one it already had.
        matcha.setVegetarianStatus(VegetarianStatus.NON_VEGETARIAN);
        IngredientResponse response = ingredientService.create(new IngredientRequest("Bột trà xanh", null, null));
        assertThat(response.getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
    }

    // UTCID08
    @Test
    void approveIngredient_untaggedIngredient_shouldStayUnknown() {
        IngredientResponse untagged = ingredientService.approve(matcha.getId(), null);
        assertThat(untagged.getVegetarianStatus()).isEqualTo(VegetarianStatus.UNKNOWN);
        assertThat(matcha.getVegetarianStatus()).isEqualTo(VegetarianStatus.UNKNOWN);
    }

    // UTCID15
    @Test
    void createIngredient_reusedAiGeneratedIngredient_shouldPublishRecommendationEvent() {
        // The AI-generated ingredient reused here may already be in published recipes.
        ingredientService.create(new IngredientRequest("Bột trà xanh", null, null, VegetarianStatus.VEGETARIAN));
        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // UTCID09
    @Test
    void approveIngredient_newNameOnly_shouldPublishRecommendationEvent() {
        // Approving under the same name changes nothing recommendations use; a new name does.
        ingredientService.approve(matcha.getId(), null);
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
        matcha.setStatus(CatalogStatus.AI_GENERATED);
        ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("Bột matcha"));
        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // ---- MeasurementUnitAliasServiceImpl.addAll / ensureUnitNameAvailable / validName ----

    private static List<SaveMeasurementUnitAliasRequest> aliasRequests(String... names) {
        return java.util.Arrays.stream(names).map(SaveMeasurementUnitAliasRequest::new).toList();
    }

    private List<String> aliasesOf(MeasurementUnit unit) {
        return unitAliases.values().stream().filter(a -> a.getUnit().getId().equals(unit.getId()))
                .map(MeasurementUnitAlias::getAlias).sorted().toList();
    }

    // UTCID01
    @Test
    void addMeasurementUnitAliasesBatch_newAliases_shouldLockRegistryAndSaveThem() {
        unitAliasService.addAll(gram, aliasRequests(" gam ", "gram"));
        assertThat(aliasesOf(gram)).containsExactly("gam", "gram");
        verify(unitAliasRepository).lockNameRegistry();
    }

    // UTCID02
    @Test
    void addMeasurementUnitAliasesBatch_nullRequests_shouldSaveNothingWithoutLocking() {
        unitAliasService.addAll(gram, null);
        verify(unitAliasRepository, never()).lockNameRegistry();
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    // UTCID03
    @Test
    void addMeasurementUnitAliasesBatch_emptyRequests_shouldSaveNothingWithoutLocking() {
        unitAliasService.addAll(gram, List.of());
        verify(unitAliasRepository, never()).lockNameRegistry();
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    // UTCID04
    @Test
    void addMeasurementUnitAliasesBatch_sameAliasTwice_shouldThrowDuplicateNamesInRequest() {
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("gam", "GAM ")), MeasurementUnitErrorCode.DUPLICATE_NAMES_IN_REQUEST);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    // UTCID05
    @Test
    void addMeasurementUnitAliasesBatch_ownUnitName_shouldBeSkipped() {
        unitAliasService.addAll(gram, aliasRequests("G", "gam"));
        assertThat(aliasesOf(gram)).containsExactly("gam");
    }

    // UTCID06
    @Test
    void addMeasurementUnitAliasesBatch_ownExistingAlias_shouldBeSkipped() {
        MeasurementUnitAlias existing = unitAlias(gram, "gam");
        when(unitAliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of(existing));
        unitAliasService.addAll(gram, aliasRequests("gam", "gram"));
        assertThat(aliasesOf(gram)).containsExactly("gam", "gram");
        verify(unitAliasRepository).saveAndFlush(any());
    }

    // UTCID07
    @Test
    void addMeasurementUnitAliasesBatch_aliasOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        MeasurementUnitAlias other = unitAlias(cup, "chén");
        when(unitAliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of(other));
        assertNames(() -> unitAliasService.addAll(gram, aliasRequests("gam", "chén")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE, "chén");
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    // UTCID08
    @Test
    void addMeasurementUnitAliasesBatch_nameOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("CỐC")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    // UTCID09
    @Test
    void addMeasurementUnitAliasesBatch_invalidAlias_shouldThrowInvalidUnitName() {
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("gam", "***")), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    // UTCID01
    @Test
    void ensureUnitNameAvailable_unusedName_shouldPass() {
        unitAliasService.ensureUnitNameAvailable("muỗng", gram.getId());
    }

    // UTCID02
    @Test
    void ensureUnitNameAvailable_ownAlias_shouldPass() {
        unitAlias(gram, "gam");
        unitAliasService.ensureUnitNameAvailable("gam", gram.getId());
    }

    // UTCID03
    @Test
    void ensureUnitNameAvailable_aliasOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        unitAlias(cup, "chén");
        assertCode(() -> unitAliasService.ensureUnitNameAvailable("chén", gram.getId()), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    // UTCID04
    @Test
    void ensureUnitNameAvailable_nameOfAnotherUnit_shouldThrowNameAlreadyInUse() {
        assertCode(() -> unitAliasService.ensureUnitNameAvailable("cốc", gram.getId()), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    // UTCID05
    @Test
    void ensureUnitNameAvailable_ownNameOnUpdate_shouldPass() {
        unitAliasService.ensureUnitNameAvailable("g", gram.getId());
    }

    // UTCID06
    @Test
    void ensureUnitNameAvailable_existingNameOnCreate_shouldThrowNameAlreadyInUse() {
        assertCode(() -> unitAliasService.ensureUnitNameAvailable("g", null), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    // UTCID01
    @Test
    void validateUnitName_extraSpaces_shouldTrimAndCollapse() {
        assertThat(unitAliasService.validName("  Muỗng   canh ")).isEqualTo("Muỗng canh");
    }

    // UTCID02
    @Test
    void validateUnitName_null_shouldThrowInvalidUnitName() {
        assertCode(() -> unitAliasService.validName(null), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    // UTCID03
    @Test
    void validateUnitName_blank_shouldThrowInvalidUnitName() {
        assertCode(() -> unitAliasService.validName("   "), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    // UTCID04
    @Test
    void validateUnitName_exactly50Characters_shouldBeAccepted() {
        assertThat(unitAliasService.validName("a".repeat(50))).hasSize(50);
    }

    // UTCID05
    @Test
    void validateUnitName_51Characters_shouldThrowInvalidUnitName() {
        assertCode(() -> unitAliasService.validName("a".repeat(51)), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    // UTCID06
    @Test
    void validateUnitName_onlySymbols_shouldThrowInvalidUnitName() {
        assertCode(() -> unitAliasService.validName("***"), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }
}
