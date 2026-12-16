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

    @Test
    void GetAllIngredients_UTCID05() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        when(ingredientRepository.findByStatus(eq(CatalogStatus.AI_GENERATED), any())).thenReturn(new PageImpl<>(List.of(matcha), pageable, 1));
        assertThat(ingredientService.getAll(CatalogStatus.AI_GENERATED, null, null, false, pageable).getContent())
                .extracting(IngredientResponse::getStatus).containsExactly(CatalogStatus.AI_GENERATED);
    }

    @Test
    void GetAllIngredients_UTCID06() {
        assertCode(() -> ingredientService.getAll(CatalogStatus.AI_GENERATED, null, null, false, pageable), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
        verify(ingredientRepository, never()).findByStatus(any(), any());
    }

    @Test
    void GetAllIngredients_UTCID07() {
        when(ingredientRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(flour), pageable, 1));
        when(recipeIngredientRepository.countByIngredientIds(anyCollection())).thenReturn(usage(flour.getId(), 7));
        PageResponse<IngredientResponse> result = ingredientService.getAll(null, null, null, false, pageable);
        assertThat(result.getContent().get(0).getUsageCount()).isEqualTo(7);
        assertThat(result.isHasNext()).isFalse();
    }

    @Test
    void GetAllTools_UTCID05() {
        TestAuth.login(UUID.randomUUID(), "ROLE_MANAGER");
        when(toolRepository.findByStatus(eq(CatalogStatus.AI_GENERATED), any())).thenReturn(new PageImpl<>(List.of(sieve), pageable, 1));
        assertThat(toolService.getAll(CatalogStatus.AI_GENERATED, null, pageable).getContent())
                .extracting(ToolResponse::getStatus).containsExactly(CatalogStatus.AI_GENERATED);
    }

    @Test
    void GetAllTools_UTCID06() {
        assertCode(() -> toolService.getAll(CatalogStatus.AI_GENERATED, null, pageable), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
        verify(toolRepository, never()).findByStatus(any(), any());
    }

    @Test
    void GetAllTools_UTCID07() {
        when(toolRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(bowl), pageable, 1));
        when(recipeToolRepository.countByToolIds(anyCollection())).thenReturn(usage(bowl.getId(), 3));
        assertThat(toolService.getAll(null, null, pageable).getContent().get(0).getUsageCount()).isEqualTo(3);
    }

    @Test
    void GetIngredientById_UTCID04() {
        assertCode(() -> ingredientService.getById(matcha.getId()), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    @Test
    void GetIngredientById_UTCID05() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        assertThat(ingredientService.getById(matcha.getId()).getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    @Test
    void GetToolById_UTCID03() {
        assertCode(() -> toolService.getById(sieve.getId()), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    @Test
    void GetToolById_UTCID04() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        assertThat(toolService.getById(sieve.getId()).getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    @Test
    void CreateIngredient_UTCID09() {
        IngredientResponse response = ingredientService.create(new IngredientRequest("BỘT TRÀ XANH", null, null));
        assertThat(response.getId()).isEqualTo(matcha.getId());
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(matcha.getName()).isEqualTo("BỘT TRÀ XANH");
    }

    @Test
    void CreateTool_UTCID07() {
        ToolResponse response = toolService.create(new ToolRequest("RÂY LỌC"));
        assertThat(response.getId()).isEqualTo(sieve.getId());
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    @Test
    void ApproveIngredient_UTCID01() {
        IngredientResponse response = ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest(null));
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getName()).isEqualTo("Bột trà xanh");
    }

    @Test
    void ApproveIngredient_UTCID02() {
        IngredientResponse response = ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("  Bột matcha  "));
        assertThat(response.getName()).isEqualTo("Bột matcha");
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    @Test
    void ApproveIngredient_UTCID03() {
        assertThat(ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("   ")).getName()).isEqualTo("Bột trà xanh");
    }

    @Test
    void ApproveIngredient_UTCID04() {
        assertThat(ingredientService.approve(matcha.getId(), null).getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    @Test
    void ApproveIngredient_UTCID05() {
        assertCode(() -> ingredientService.approve(flour.getId(), null), RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void ApproveIngredient_UTCID06() {
        assertCode(() -> ingredientService.approve(UUID.randomUUID(), null), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    @Test
    void ApproveIngredient_UTCID07() {
        assertCode(() -> ingredientService.approve(matcha.getId(), new ApproveCatalogItemRequest("bột mì")), IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        assertThat(matcha.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void ApproveTool_UTCID01() {
        ToolResponse response = toolService.approve(sieve.getId(), null);
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getName()).isEqualTo("Rây lọc");
    }

    @Test
    void ApproveTool_UTCID02() {
        assertThat(toolService.approve(sieve.getId(), new ApproveCatalogItemRequest(" Rây bột ")).getName()).isEqualTo("Rây bột");
    }

    @Test
    void ApproveTool_UTCID03() {
        assertCode(() -> toolService.approve(bowl.getId(), null), RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        verify(toolRepository, never()).saveAndFlush(any());
    }

    @Test
    void ApproveTool_UTCID04() {
        assertCode(() -> toolService.approve(UUID.randomUUID(), null), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    @Test
    void ApproveTool_UTCID05() {
        when(toolRepository.existsByNormalizedNameAndIdNot("Tô trộn", sieve.getId())).thenReturn(true);
        assertCode(() -> toolService.approve(sieve.getId(), new ApproveCatalogItemRequest("Tô trộn")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
        assertThat(sieve.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    @Test
    void ApproveTool_UTCID06() {
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("duplicate")).when(toolRepository).saveAndFlush(any());
        assertCode(() -> toolService.approve(sieve.getId(), new ApproveCatalogItemRequest("Rây inox")), RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS);
    }

    @Test
    void GetAllMeasurementUnits_UTCID01() {
        when(unitRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(gram), pageable, 1));
        when(recipeIngredientRepository.countByUnitIds(anyCollection())).thenReturn(usage(gram.getId(), 12));
        PageResponse<MeasurementUnitResponse> result = unitService.getAll(null, null, pageable);
        assertThat(result.getContent()).extracting(MeasurementUnitResponse::getName).containsExactly("g");
        assertThat(result.getContent().get(0).getUsageCount()).isEqualTo(12);
    }

    @Test
    void GetAllMeasurementUnits_UTCID02() {
        when(unitRepository.findByStatusAndNameContainingIgnoreCase(eq(CatalogStatus.PUBLISHED), eq("gam"), any()))
                .thenReturn(new PageImpl<>(List.of(gram), pageable, 1));
        assertThat(unitService.getAll(null, "  gam ", pageable).getContent()).hasSize(1);
    }

    @Test
    void GetAllMeasurementUnits_UTCID03() {
        when(unitRepository.findByStatus(eq(CatalogStatus.PUBLISHED), any())).thenReturn(new PageImpl<>(List.of(gram), pageable, 1));
        assertThat(unitService.getAll(null, "  ", pageable).getContent()).hasSize(1);
        verify(unitRepository, never()).findByStatusAndNameContainingIgnoreCase(any(), any(), any());
    }

    @Test
    void GetAllMeasurementUnits_UTCID04() {
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        when(unitRepository.findByStatus(eq(CatalogStatus.AI_GENERATED), any())).thenReturn(new PageImpl<>(List.of(cup), pageable, 1));
        assertThat(unitService.getAll(CatalogStatus.AI_GENERATED, null, pageable).getContent())
                .extracting(MeasurementUnitResponse::getStatus).containsExactly(CatalogStatus.AI_GENERATED);
    }

    @Test
    void GetAllMeasurementUnits_UTCID05() {
        assertCode(() -> unitService.getAll(CatalogStatus.AI_GENERATED, null, pageable), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    @Test
    void GetMeasurementUnitById_UTCID01() {
        unitAlias(gram, "gam");
        MeasurementUnitResponse response = unitService.getById(gram.getId());
        assertThat(response.getName()).isEqualTo("g");
        assertThat(response.getAliases()).extracting(MeasurementUnitAliasResponse::alias).containsExactly("gam");
        assertThat(response.getUsageCount()).isZero();
    }

    @Test
    void GetMeasurementUnitById_UTCID02() {
        assertCode(() -> unitService.getById(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    @Test
    void GetMeasurementUnitById_UTCID03() {
        assertCode(() -> unitService.getById(cup.getId()), RecipeCatalogErrorCode.STATUS_FORBIDDEN);
    }

    @Test
    void GetMeasurementUnitById_UTCID04() {
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        assertThat(unitService.getById(cup.getId()).getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    private static MeasurementUnitRequest unitRequest(String name, List<SaveMeasurementUnitAliasRequest> aliases) {
        return new MeasurementUnitRequest(name, aliases);
    }

    @Test
    void CreateMeasurementUnit_UTCID01() {
        MeasurementUnitResponse response = unitService.create(unitRequest("ml", List.of(new SaveMeasurementUnitAliasRequest("mililit"))));
        assertThat(response.getName()).isEqualTo("ml");
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getAliases()).extracting(MeasurementUnitAliasResponse::alias).containsExactly("mililit");
    }

    @Test
    void CreateMeasurementUnit_UTCID02() {
        MeasurementUnitResponse response = unitService.create(unitRequest("  muỗng canh ", null));
        assertThat(response.getName()).isEqualTo("muỗng canh");
        assertThat(response.getAliases()).isEmpty();
    }

    @Test
    void CreateMeasurementUnit_UTCID03() {
        MeasurementUnitResponse response = unitService.create(unitRequest("CỐC", null));
        assertThat(response.getId()).isEqualTo(cup.getId());
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    @Test
    void CreateMeasurementUnit_UTCID04() {
        assertThat(unitService.create(unitRequest("u".repeat(50), null)).getName()).hasSize(50);
    }

    @Test
    void CreateMeasurementUnit_UTCID05() {
        assertCode(() -> unitService.create(unitRequest("u".repeat(51), null)), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
        verify(unitRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateMeasurementUnit_UTCID06() {
        assertCode(() -> unitService.create(unitRequest("G", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        verify(unitRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateMeasurementUnit_UTCID07() {
        unitAlias(gram, "gam");
        assertCode(() -> unitService.create(unitRequest("Gam", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        verify(unitRepository, never()).saveAndFlush(any());
    }

    @Test
    void CreateMeasurementUnit_UTCID08() {
        assertCode(() -> unitService.create(unitRequest("ml", List.of(new SaveMeasurementUnitAliasRequest("mili"),
                new SaveMeasurementUnitAliasRequest("MILI")))), MeasurementUnitErrorCode.DUPLICATE_NAMES_IN_REQUEST);
    }

    @Test
    void UpdateMeasurementUnit_UTCID01() {
        assertThat(unitService.update(gram.getId(), unitRequest("gram", null)).getName()).isEqualTo("gram");
    }

    @Test
    void UpdateMeasurementUnit_UTCID02() {
        assertThat(unitService.update(gram.getId(), unitRequest("g", null)).getName()).isEqualTo("g");
    }

    @Test
    void UpdateMeasurementUnit_UTCID03() {
        when(unitRepository.existsByNormalizedNameAndIdNot("cốc", gram.getId())).thenReturn(true);
        assertCode(() -> unitService.update(gram.getId(), unitRequest("cốc", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        assertThat(gram.getName()).isEqualTo("g");
    }

    @Test
    void UpdateMeasurementUnit_UTCID04() {
        assertCode(() -> unitService.update(gram.getId(), unitRequest("", null)), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    @Test
    void UpdateMeasurementUnit_UTCID05() {
        assertCode(() -> unitService.update(UUID.randomUUID(), unitRequest("kg", null)), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    @Test
    void UpdateMeasurementUnit_UTCID06() {
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("duplicate")).when(unitRepository).saveAndFlush(any());
        assertCode(() -> unitService.update(gram.getId(), unitRequest("gram", null)), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    @Test
    void ApproveMeasurementUnit_UTCID01() {
        MeasurementUnitResponse response = unitService.approve(cup.getId(), null);
        assertThat(response.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
        assertThat(response.getName()).isEqualTo("cốc");
    }

    @Test
    void ApproveMeasurementUnit_UTCID02() {
        assertThat(unitService.approve(cup.getId(), new ApproveCatalogItemRequest(" chén ")).getName()).isEqualTo("chén");
    }

    @Test
    void ApproveMeasurementUnit_UTCID03() {
        assertCode(() -> unitService.approve(gram.getId(), null), RecipeCatalogErrorCode.ALREADY_PUBLISHED);
    }

    @Test
    void ApproveMeasurementUnit_UTCID04() {
        assertCode(() -> unitService.approve(UUID.randomUUID(), null), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    @Test
    void ApproveMeasurementUnit_UTCID05() {
        assertCode(() -> unitService.approve(cup.getId(), new ApproveCatalogItemRequest("G")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        assertThat(cup.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    @Test
    void DeleteMeasurementUnit_UTCID01() {
        unitService.delete(cup.getId());
        verify(unitRepository).delete(cup);
    }

    @Test
    void DeleteMeasurementUnit_UTCID02() {
        when(recipeIngredientRepository.countByUnitIds(List.of(gram.getId()))).thenReturn(usage(gram.getId(), 2));
        assertCode(() -> unitService.delete(gram.getId()), MeasurementUnitErrorCode.UNIT_IN_USE);
        verify(unitRepository, never()).delete(any());
    }

    @Test
    void DeleteMeasurementUnit_UTCID03() {
        assertCode(() -> unitService.delete(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
        verify(unitRepository, never()).delete(any());
    }

    @Test
    void GetMeasurementUnitAliases_UTCID01() {
        unitAlias(gram, "gam");
        unitAlias(gram, "gram");
        assertThat(unitAliasService.getAliases(gram.getId())).hasSize(2);
    }

    @Test
    void GetMeasurementUnitAliases_UTCID02() {
        assertThat(unitAliasService.getAliases(cup.getId())).isEmpty();
    }

    @Test
    void GetMeasurementUnitAliases_UTCID03() {
        assertCode(() -> unitAliasService.getAliases(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    @Test
    void AddMeasurementUnitAlias_UTCID01() {
        MeasurementUnitAliasResponse response = unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("  Gam "));
        assertThat(response.alias()).isEqualTo("Gam");
        assertThat(response.normalizedAlias()).isEqualTo("gam");
        assertThat(response.unitId()).isEqualTo(gram.getId());
    }

    @Test
    void AddMeasurementUnitAlias_UTCID02() {
        unitAlias(gram, "gam");
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("GAM")), MeasurementUnitErrorCode.ALIAS_ALREADY_EXISTS);
    }

    @Test
    void AddMeasurementUnitAlias_UTCID03() {
        unitAlias(cup, "chén");
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("chén")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    @Test
    void AddMeasurementUnitAlias_UTCID04() {
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("CỐC")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    @Test
    void AddMeasurementUnitAlias_UTCID05() {
        assertCode(() -> unitAliasService.add(UUID.randomUUID(), new SaveMeasurementUnitAliasRequest("gam")), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    @Test
    void AddMeasurementUnitAlias_UTCID06() {
        assertCode(() -> unitAliasService.add(gram.getId(), new SaveMeasurementUnitAliasRequest("***")), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    @Test
    void UpdateMeasurementUnitAlias_UTCID01() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        assertThat(unitAliasService.update(gram.getId(), alias.getId(), new SaveMeasurementUnitAliasRequest("gờ ram")).alias()).isEqualTo("gờ ram");
    }

    @Test
    void UpdateMeasurementUnitAlias_UTCID02() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        assertThat(unitAliasService.update(gram.getId(), alias.getId(), new SaveMeasurementUnitAliasRequest("GAM")).alias()).isEqualTo("GAM");
    }

    @Test
    void UpdateMeasurementUnitAlias_UTCID03() {
        assertCode(() -> unitAliasService.update(gram.getId(), UUID.randomUUID(), new SaveMeasurementUnitAliasRequest("gam")),
                MeasurementUnitErrorCode.ALIAS_NOT_FOUND);
    }

    @Test
    void UpdateMeasurementUnitAlias_UTCID04() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        unitAlias(cup, "chén");
        assertCode(() -> unitAliasService.update(gram.getId(), alias.getId(), new SaveMeasurementUnitAliasRequest("chén")),
                MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        assertThat(alias.getAlias()).isEqualTo("gam");
    }

    @Test
    void DeleteMeasurementUnitAlias_UTCID01() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        unitAliasService.delete(gram.getId(), alias.getId());
        verify(unitAliasRepository).delete(alias);
    }

    @Test
    void DeleteMeasurementUnitAlias_UTCID02() {
        MeasurementUnitAlias alias = unitAlias(gram, "gam");
        assertCode(() -> unitAliasService.delete(cup.getId(), alias.getId()), MeasurementUnitErrorCode.ALIAS_NOT_FOUND);
        verify(unitAliasRepository, never()).delete(any());
    }

    @Test
    void RequirePublishedIngredient_UTCID01() {
        assertThat(resolver.requirePublishedIngredient(flour.getId())).isSameAs(flour);
    }

    @Test
    void RequirePublishedIngredient_UTCID02() {
        assertThatThrownBy(() -> resolver.requirePublishedIngredient(matcha.getId())).isInstanceOf(AppException.class)
                .hasMessage("'Bột trà xanh' has not been approved yet")
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeCatalogErrorCode.NOT_PUBLISHED));
    }

    @Test
    void RequirePublishedIngredient_UTCID03() {
        assertCode(() -> resolver.requirePublishedIngredient(UUID.randomUUID()), IngredientAliasErrorCode.INGREDIENT_NOT_FOUND);
    }

    @Test
    void PublishedUnitOrNull_UTCID01() {
        assertThat(resolver.publishedUnitOrNull(gram.getId())).isSameAs(gram);
    }

    @Test
    void PublishedUnitOrNull_UTCID02() {
        assertThat(resolver.publishedUnitOrNull(null)).isNull();
        verify(unitRepository, never()).findById(any());
    }

    @Test
    void PublishedUnitOrNull_UTCID03() {
        assertCode(() -> resolver.publishedUnitOrNull(cup.getId()), RecipeCatalogErrorCode.NOT_PUBLISHED);
    }

    @Test
    void PublishedUnitOrNull_UTCID04() {
        assertCode(() -> resolver.publishedUnitOrNull(UUID.randomUUID()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    @Test
    void FindOrCreateAiIngredient_UTCID01() {
        when(ingredientRepository.findByNormalizedName("Bột hạnh nhân")).thenReturn(Optional.of(
                Ingredient.builder().id(UUID.randomUUID()).name("Bột hạnh nhân").status(CatalogStatus.AI_GENERATED).build()));
        Ingredient result = resolver.findOrCreateAiIngredient("  Bột hạnh nhân ");
        verify(ingredientRepository).insertAiGeneratedIfAbsent("Bột hạnh nhân");
        assertThat(result.getStatus()).isEqualTo(CatalogStatus.AI_GENERATED);
    }

    @Test
    void FindOrCreateAiIngredient_UTCID02() {
        when(ingredientRepository.findByNormalizedName("Bột mì")).thenReturn(Optional.of(flour));
        assertThat(resolver.findOrCreateAiIngredient("Bột mì")).isSameAs(flour);
        assertThat(flour.getStatus()).isEqualTo(CatalogStatus.PUBLISHED);
    }

    @Test
    void FindOrCreateAiIngredient_UTCID03() {
        assertCode(() -> resolver.findOrCreateAiIngredient("  "), CommonErrorCode.INVALID_REQUEST);
        verify(ingredientRepository, never()).insertAiGeneratedIfAbsent(any());
    }

    @Test
    void FindOrCreateAiIngredient_UTCID04() {
        assertThatThrownBy(() -> resolver.findOrCreateAiIngredient("Bơ")).isInstanceOf(AppException.class)
                .hasMessage("Could not create catalog item 'Bơ'");
    }

    @Test
    void FindOrCreateAiUnit_UTCID01() {
        when(unitRepository.findByNormalizedName("muỗng")).thenReturn(Optional.of(cup));
        assertThat(resolver.findOrCreateAiUnit(" muỗng ")).isSameAs(cup);
        verify(unitRepository).insertAiGeneratedIfAbsent("muỗng");
    }

    @Test
    void FindOrCreateAiUnit_UTCID02() {
        String longName = "đơn vị " + "x".repeat(60);
        String expected = longName.substring(0, 50).trim();
        when(unitRepository.findByNormalizedName(expected)).thenReturn(Optional.of(cup));
        resolver.findOrCreateAiUnit(longName);
        verify(unitRepository).insertAiGeneratedIfAbsent(expected);
    }

    @Test
    void FindOrCreateAiUnit_UTCID03() {
        assertCode(() -> resolver.findOrCreateAiUnit(null), CommonErrorCode.INVALID_REQUEST);
    }

    private Map<String, MeasurementUnit> index(boolean publishedOnly) {
        when(unitRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(gram));
        when(unitAliasRepository.findAll()).thenReturn(new ArrayList<>(unitAliases.values()));
        return resolver.unitIndex(publishedOnly);
    }

    @Test
    void ResolveUnit_UTCID01() {
        assertThat(resolver.resolveUnit(" G ", index(true))).contains(gram);
    }

    @Test
    void ResolveUnit_UTCID02() {
        unitAlias(gram, "gam");
        assertThat(resolver.resolveUnit("Gam", index(true))).contains(gram);
    }

    @Test
    void ResolveUnit_UTCID03() {
        assertThat(resolver.resolveUnit("cốc", index(true))).isEmpty();
        assertThat(resolver.resolveUnit("cốc", index(false))).contains(cup);
    }

    @Test
    void ResolveUnit_UTCID04() {
        Map<String, MeasurementUnit> idx = index(true);
        assertThat(resolver.resolveUnit(null, idx)).isEmpty();
        assertThat(resolver.resolveUnit("   ", idx)).isEmpty();
    }

    @Test
    void ResolveUnit_UTCID05() {
        assertThat(resolver.resolveUnit("kg", index(true))).isEmpty();
    }

    @Test
    void ResolveUnit_UTCID06() {
        unitAlias(cup, "chén");
        Map<String, MeasurementUnit> idx = index(true);
        assertThat(resolver.resolveUnit("chén", idx)).isEmpty();
        assertThat(idx).doesNotContainKey("chén");
        assertThat(idx.values()).allSatisfy(u -> assertThat(u.getStatus()).isEqualTo(CatalogStatus.PUBLISHED));
        assertThat((Collection<MeasurementUnit>) idx.values()).contains(gram);
    }

    @Test
    void CreateIngredient_UTCID12() {
        // Staff create the name of an AI-generated ingredient: it is reused and gets the tag sent.
        IngredientResponse response = ingredientService.create(
                new IngredientRequest("Bột trà xanh", null, null, VegetarianStatus.VEGETARIAN));
        assertThat(response.getId()).isEqualTo(matcha.getId());
        assertThat(response.getVegetarianStatus()).isEqualTo(VegetarianStatus.VEGETARIAN);
    }

    @Test
    void CreateIngredient_UTCID13() {
        // Without a tag the reused ingredient keeps the one it already had.
        matcha.setVegetarianStatus(VegetarianStatus.NON_VEGETARIAN);
        IngredientResponse response = ingredientService.create(new IngredientRequest("Bột trà xanh", null, null));
        assertThat(response.getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
    }

    @Test
    void ApproveIngredient_UTCID08() {
        IngredientResponse untagged = ingredientService.approve(matcha.getId(), null);
        assertThat(untagged.getVegetarianStatus()).isEqualTo(VegetarianStatus.UNKNOWN);
        assertThat(matcha.getVegetarianStatus()).isEqualTo(VegetarianStatus.UNKNOWN);
    }

    @Test
    void CreateIngredient_UTCID15() {
        // The AI-generated ingredient reused here may already be in published recipes.
        ingredientService.create(new IngredientRequest("Bột trà xanh", null, null, VegetarianStatus.VEGETARIAN));
        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void ApproveIngredient_UTCID09() {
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

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID01() {
        unitAliasService.addAll(gram, aliasRequests(" gam ", "gram"));
        assertThat(aliasesOf(gram)).containsExactly("gam", "gram");
        verify(unitAliasRepository).lockNameRegistry();
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID02() {
        unitAliasService.addAll(gram, null);
        verify(unitAliasRepository, never()).lockNameRegistry();
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID03() {
        unitAliasService.addAll(gram, List.of());
        verify(unitAliasRepository, never()).lockNameRegistry();
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID04() {
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("gam", "GAM ")), MeasurementUnitErrorCode.DUPLICATE_NAMES_IN_REQUEST);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID05() {
        unitAliasService.addAll(gram, aliasRequests("G", "gam"));
        assertThat(aliasesOf(gram)).containsExactly("gam");
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID06() {
        MeasurementUnitAlias existing = unitAlias(gram, "gam");
        when(unitAliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of(existing));
        unitAliasService.addAll(gram, aliasRequests("gam", "gram"));
        assertThat(aliasesOf(gram)).containsExactly("gam", "gram");
        verify(unitAliasRepository).saveAndFlush(any());
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID07() {
        MeasurementUnitAlias other = unitAlias(cup, "chén");
        when(unitAliasRepository.findAllByNormalizedAliasIn(anyCollection())).thenReturn(List.of(other));
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("gam", "chén")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID08() {
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("CỐC")), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    @Test
    void AddMeasurementUnitAliasesBatch_UTCID09() {
        assertCode(() -> unitAliasService.addAll(gram, aliasRequests("gam", "***")), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
        verify(unitAliasRepository, never()).saveAndFlush(any());
    }

    @Test
    void EnsureUnitNameAvailable_UTCID01() {
        unitAliasService.ensureUnitNameAvailable("muỗng", gram.getId());
    }

    @Test
    void EnsureUnitNameAvailable_UTCID02() {
        unitAlias(gram, "gam");
        unitAliasService.ensureUnitNameAvailable("gam", gram.getId());
    }

    @Test
    void EnsureUnitNameAvailable_UTCID03() {
        unitAlias(cup, "chén");
        assertCode(() -> unitAliasService.ensureUnitNameAvailable("chén", gram.getId()), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    @Test
    void EnsureUnitNameAvailable_UTCID04() {
        assertCode(() -> unitAliasService.ensureUnitNameAvailable("cốc", gram.getId()), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    @Test
    void EnsureUnitNameAvailable_UTCID05() {
        unitAliasService.ensureUnitNameAvailable("g", gram.getId());
    }

    @Test
    void EnsureUnitNameAvailable_UTCID06() {
        assertCode(() -> unitAliasService.ensureUnitNameAvailable("g", null), MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
    }

    @Test
    void ValidateUnitName_UTCID01() {
        assertThat(unitAliasService.validName("  Muỗng   canh ")).isEqualTo("Muỗng canh");
    }

    @Test
    void ValidateUnitName_UTCID02() {
        assertCode(() -> unitAliasService.validName(null), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    @Test
    void ValidateUnitName_UTCID03() {
        assertCode(() -> unitAliasService.validName("   "), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    @Test
    void ValidateUnitName_UTCID04() {
        assertThat(unitAliasService.validName("a".repeat(50))).hasSize(50);
    }

    @Test
    void ValidateUnitName_UTCID05() {
        assertCode(() -> unitAliasService.validName("a".repeat(51)), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }

    @Test
    void ValidateUnitName_UTCID06() {
        assertCode(() -> unitAliasService.validName("***"), MeasurementUnitErrorCode.INVALID_UNIT_NAME);
    }
}
