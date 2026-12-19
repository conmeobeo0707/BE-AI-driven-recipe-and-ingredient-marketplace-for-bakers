package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.recipe.service.RecipeDietService;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergen;
import com.manhnv.capstonebakerai.allergen.service.RecipeAllergenService;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.recipe.dto.request.IngredientEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.ToolEmbeddedRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeSummaryResponse;
import com.manhnv.capstonebakerai.recipe.helper.RecipeDeletionHelper;
import jakarta.persistence.Query;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.helper.RecipeMediaHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepDurationHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeUnitConversionHelper;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.exception.MeasurementUnitErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings({"unchecked", "rawtypes"})
class RecipeServiceImplUnitTest {

    private final RecipeRepository repository = mock(RecipeRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final RecipeCategoryRepository categoryRepository = mock(RecipeCategoryRepository.class);
    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final CatalogItemResolver catalogItemResolver = new CatalogItemResolver(ingredientRepository, toolRepository,
            unitRepository, mock(MeasurementUnitAliasRepository.class), new IngredientNormalizer());
    private final UUID gramId = UUID.randomUUID();
    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeToolRepository recipeToolRepository = mock(RecipeToolRepository.class);
    private final RecipeStepRepository recipeStepRepository = mock(RecipeStepRepository.class);
    private final RecipeImageRepository recipeImageRepository = mock(RecipeImageRepository.class);
    private final RecipeStepImageRepository recipeStepImageRepository = mock(RecipeStepImageRepository.class);
    private final RecipeStepIngredientRepository stepIngredientRepository = mock(RecipeStepIngredientRepository.class);
    private final RecipeStepToolRepository stepToolRepository = mock(RecipeStepToolRepository.class);
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final MediaCleanupService cleanupService = mock(MediaCleanupService.class);
    private final UserSummaryService userSummaryService = mock(UserSummaryService.class);
    private final RecipeAllergenService recipeAllergenService = mock(RecipeAllergenService.class);
    private final RecipeDietService recipeDietService = mock(RecipeDietService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final Query bulkQuery = mock(Query.class);
    private final List<String> executedStatements = new ArrayList<>();

    private RecipeServiceImpl service;

    private final UUID userA = UUID.randomUUID();
    private final UUID userB = UUID.randomUUID();
    private final UUID categoryId = UUID.randomUUID();
    private final UUID flourId = UUID.randomUUID();
    private final UUID sugarId = UUID.randomUUID();
    private final UUID bowlId = UUID.randomUUID();
    private final Map<UUID, Media> mediaStore = new HashMap<>();
    private final AtomicReference<Recipe> saved = new AtomicReference<>();
    private final UserSummaryResponse summaryA = new UserSummaryResponse(UUID.randomUUID(), "Owner A", null);

    @BeforeEach
    void setUp() {
        RecipeMediaHelper mediaHelper = new RecipeMediaHelper(mediaRepository, recipeStepImageRepository, cleanupService);
        RecipeDeletionHelper deletionHelper = new RecipeDeletionHelper(recipeImageRepository, recipeStepImageRepository, mediaHelper,
                event -> executedStatements.add("EVENT " + event));
        ReflectionTestUtils.setField(deletionHelper, "entityManager", entityManager);
        service = new RecipeServiceImpl(repository, userRepository, categoryRepository, catalogItemResolver,
                recipeIngredientRepository, recipeToolRepository, recipeStepRepository,
                recipeImageRepository, recipeStepImageRepository,
                mediaHelper,
                new RecipeStepResourceHelper(stepIngredientRepository, stepToolRepository, recipeIngredientRepository, recipeToolRepository),
                new RecipeStepDurationHelper(), userSummaryService, deletionHelper, recipeAllergenService,
                recipeDietService, eventPublisher,
                new RecipeUnitConversionHelper(new UnitConverter(new IngredientNormalizer()), catalogItemResolver));
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        when(entityManager.createQuery(anyString())).thenAnswer(inv -> {
            executedStatements.add(inv.getArgument(0));
            return bulkQuery;
        });
        when(bulkQuery.setParameter(anyString(), any())).thenReturn(bulkQuery);
        when(userSummaryService.getSummary(userA)).thenReturn(summaryA);
        when(userRepository.findById(userA)).thenReturn(Optional.of(User.builder().userId(userA).build()));
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(RecipeCategory.builder().id(categoryId).name("Bánh ngọt").build()));
        when(ingredientRepository.findById(flourId)).thenReturn(Optional.of(Ingredient.builder().id(flourId).name("Bột mì").build()));
        when(ingredientRepository.findById(sugarId)).thenReturn(Optional.of(Ingredient.builder().id(sugarId).name("Đường").build()));
        when(toolRepository.findById(bowlId)).thenReturn(Optional.of(Tool.builder().id(bowlId).name("Tô trộn").build()));
        when(unitRepository.findById(gramId)).thenReturn(Optional.of(MeasurementUnit.builder().id(gramId).name("g").build()));
        when(mediaRepository.findAllById(anyCollection())).thenAnswer(inv -> {
            List<Media> found = new ArrayList<>();
            for (Object id : (Collection<?>) inv.getArgument(0)) {
                if (mediaStore.containsKey(id)) found.add(mediaStore.get(id));
            }
            return found;
        });
        when(repository.save(any(Recipe.class))).thenAnswer(inv -> {
            Recipe recipe = inv.getArgument(0);
            if (recipe.getId() == null) recipe.setId(UUID.randomUUID());
            saved.set(recipe);
            return recipe;
        });
        when(repository.findById(any(UUID.class))).thenAnswer(inv -> {
            Recipe recipe = saved.get();
            return recipe != null && inv.getArgument(0).equals(recipe.getId()) ? Optional.of(recipe) : Optional.empty();
        });
        when(recipeToolRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(recipeIngredientRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(recipeImageRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(recipeStepImageRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(stepIngredientRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(stepToolRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(recipeStepRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<RecipeStep> steps = inv.getArgument(0);
            steps.forEach(step -> step.setId(UUID.randomUUID()));
            return steps;
        });
        TestAuth.beginTx();
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private Recipe stored(RecipeStatus status, UUID ownerId) {
        Recipe recipe = Recipe.builder().id(UUID.randomUUID()).title("Bánh flan").recipeStatus(status)
                .difficulty(DifficultyEnum.EASY)
                .user(ownerId == null ? null : User.builder().userId(ownerId).build()).build();
        saved.set(recipe);
        return recipe;
    }

    private Media media(MediaType type, MediaStatus status) {
        Media media = Media.builder().id(UUID.randomUUID()).type(type).status(status).url("https://cdn/x").build();
        mediaStore.put(media.getId(), media);
        return media;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private static RecipeStepEmbeddedRequest step(int number, RecipeStepType type, Integer duration,
                                                  List<IngredientEmbeddedRequest> ingredients, List<ToolEmbeddedRequest> tools) {
        return RecipeStepEmbeddedRequest.builder().stepNumber(number).instruction("Bước " + number)
                .recipeStepType(type).durationMinutes(duration).ingredients(ingredients).tools(tools).build();
    }

    private IngredientEmbeddedRequest flour(String qty) {
        return IngredientEmbeddedRequest.builder().ingredientId(flourId).quantity(new BigDecimal(qty)).unitId(gramId).build();
    }

    private ToolEmbeddedRequest bowl(String qty) {
        return ToolEmbeddedRequest.builder().toolId(bowlId).quantity(new BigDecimal(qty)).build();
    }

    private RecipeRequest.RecipeRequestBuilder validRequest() {
        return RecipeRequest.builder().categoryId(categoryId).title("Bánh mì chảo").difficulty(DifficultyEnum.EASY)
                .prepTimeMinutes(10).cookTimeMinutes(25).servings(2).recipeStatus(RecipeStatus.DRAFT)
                .ingredients(List.of(flour("200"))).tools(List.of(bowl("1")))
                .steps(List.of(
                        step(1, RecipeStepType.PREPARATION, 10, List.of(flour("100")), List.of(bowl("1"))),
                        step(2, RecipeStepType.COOKING, 20, List.of(flour("100")), null),
                        step(3, RecipeStepType.COOKING, 5, null, null)));
    }

    private RecipeResponse create(RecipeRequest request) {
        saved.set(null);
        return service.create(request);
    }

    // UTCID01
    @Test
    void getRecipeById_publishedRecipe_shouldReturnItWithOwnerAndCountView() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_CUSTOMER");
        RecipeResponse response = service.getById(recipe.getId());
        assertThat(response.getId()).isEqualTo(recipe.getId());
        assertThat(response.getUser()).isEqualTo(summaryA);
        verify(repository).incrementViewCount(recipe.getId());
    }

    // UTCID02
    @Test
    void getRecipeById_ownPersonalRecipe_shouldReturnIt() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeResponse response = service.getById(recipe.getId());
        assertThat(response.getUser()).isEqualTo(summaryA);
        verify(repository).incrementViewCount(recipe.getId());
    }

    // UTCID03
    @Test
    void getRecipeById_draftRecipe_shouldBeVisibleOnlyToRecipeManagers() {
        Recipe recipe = stored(RecipeStatus.DRAFT, userA);
        TestAuth.login(userB, "ROLE_CUSTOMER");
        assertCode(() -> service.getById(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        TestAuth.anonymous();
        assertCode(() -> service.getById(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).incrementViewCount(any());
        TestAuth.login(userB, "ROLE_BAKER_STAFF");
        assertThat(service.getById(recipe.getId()).getRecipeStatus()).isEqualTo(RecipeStatus.DRAFT);
    }

    // UTCID04
    @Test
    void getRecipeById_hiddenRecipe_shouldBeVisibleOnlyToRecipeManagers() {
        Recipe recipe = stored(RecipeStatus.HIDDEN, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> service.getById(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        TestAuth.login(userB, "ROLE_STAFF");
        assertCode(() -> service.getById(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).incrementViewCount(any());
        TestAuth.login(userB, "ROLE_BAKER_STAFF");
        assertThat(service.getById(recipe.getId()).getRecipeStatus()).isEqualTo(RecipeStatus.HIDDEN);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID05
    @Test
    void getRecipeById_recipeWithoutOwner_shouldReturnNullUser() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, null);
        TestAuth.anonymous();
        RecipeResponse response = service.getById(recipe.getId());
        assertThat(response.getUser()).isNull();
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID06
    @Test
    void getRecipeById_personalRecipeOfAnotherCustomer_shouldThrowRecipeNotFound() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userB, "ROLE_CUSTOMER");
        assertCode(() -> service.getById(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID07
    @Test
    void getRecipeById_personalRecipeAsAnonymous_shouldThrowRecipeNotFound() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.anonymous();
        assertCode(() -> service.getById(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID08
    @Test
    void getRecipeById_unknownId_shouldThrowRecipeNotFound() {
        TestAuth.login(userB, "ROLE_CUSTOMER");
        assertCode(() -> service.getById(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID01
    @Test
    void getRecipeDetail_publishedRecipe_shouldReturnOwnerSummary() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        assertThat(service.getDetail(recipe.getId()).getUser()).isEqualTo(summaryA);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID02
    @Test
    void getRecipeDetail_personalRecipe_shouldReturnIt() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        assertThat(service.getDetail(recipe.getId()).getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID03
    @Test
    void getRecipeDetail_recipeWithoutOwner_shouldReturnNullUser() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, null);
        assertThat(service.getDetail(recipe.getId()).getUser()).isNull();
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID04
    @Test
    void getRecipeDetail_unknownId_shouldThrowRecipeNotFound() {
        assertCode(() -> service.getDetail(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).incrementViewCount(any());
    }

    // UTCID01
    @Test
    void createRecipe_publishedWithStepsAndResources_shouldSaveEverythingAndSetPublishedAt() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeResponse response = create(validRequest().recipeStatus(RecipeStatus.PUBLISHED).build());
        assertThat(response.getId()).isNotNull();
        assertThat(response.getPublishedAt()).isNotNull();
        ArgumentCaptor<List> steps = ArgumentCaptor.forClass(List.class);
        verify(recipeStepRepository).saveAll(steps.capture());
        assertThat(steps.getValue()).hasSize(3);
        verify(recipeIngredientRepository).saveAll(anyList());
        verify(recipeToolRepository).saveAll(anyList());
        verify(stepIngredientRepository, times(3)).saveAll(anyList());
    }

    // UTCID02
    @Test
    void createRecipe_withVideoAndImages_shouldAttachMediaInOrder() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        Media video = media(MediaType.VIDEO, MediaStatus.TEMP);
        Media image1 = media(MediaType.IMAGE, MediaStatus.TEMP);
        Media image2 = media(MediaType.IMAGE, MediaStatus.TEMP);
        Media stepImage = media(MediaType.IMAGE, MediaStatus.TEMP);
        List<RecipeStepEmbeddedRequest> steps = new ArrayList<>(validRequest().build().getSteps());
        steps.get(0).setImageIds(List.of(stepImage.getId()));
        RecipeResponse response = create(validRequest().videoId(video.getId())
                .imageIds(List.of(image1.getId(), image2.getId())).steps(steps).build());
        assertThat(response.getPublishedAt()).isNull();
        assertThat(List.of(video, image1, image2, stepImage))
                .allSatisfy(m -> {
                    assertThat(m.getStatus()).isEqualTo(MediaStatus.ATTACHED);
                    assertThat(m.getTempSince()).isNull();
                });
        ArgumentCaptor<List<RecipeImage>> images = ArgumentCaptor.forClass(List.class);
        verify(recipeImageRepository).saveAll(images.capture());
        assertThat(images.getValue()).extracting(RecipeImage::getSortOrder).containsExactly(1, 2);
    }

    // UTCID03
    @Test
    void createRecipe_personalWithOnlyRequiredFields_shouldCreateRecipe() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeResponse response = create(RecipeRequest.builder().title("Trà sữa").difficulty(DifficultyEnum.EASY)
                .recipeStatus(RecipeStatus.PERSONAL).build());
        assertThat(response.getId()).isNotNull();
        assertThat(response.getPublishedAt()).isNull();
        assertThat(response.getCategoryId()).isNull();
        verify(categoryRepository, never()).findById(any());
    }

    // UTCID04
    @Test
    void createRecipe_unknownUser_shouldThrowUserNotFound() {
        UUID unknown = UUID.randomUUID();
        TestAuth.login(unknown, "ROLE_CUSTOMER");
        assertCode(() -> create(RecipeRequest.builder().title("x").difficulty(DifficultyEnum.EASY)
                .recipeStatus(RecipeStatus.DRAFT).build()), RecipeErrorCode.USER_NOT_FOUND);
        verify(repository, never()).save(any());
    }

    // UTCID05
    @Test
    void createRecipe_unknownCategory_shouldThrowCategoryNotFound() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> create(validRequest().categoryId(UUID.randomUUID()).build()), RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
        verify(repository, never()).save(any());
    }

    // UTCID06
    @Test
    void createRecipe_stepNumberWithGap_shouldThrowNotContinuous() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeRequest request = validRequest().prepTimeMinutes(10).cookTimeMinutes(20).steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(flour("100")), null),
                step(3, RecipeStepType.COOKING, 20, List.of(flour("100")), null))).build();
        assertThatThrownBy(() -> create(request)).hasMessage("Step number must be continuous starting from 1");
        verify(repository, never()).save(any());
    }

    // UTCID07
    @Test
    void createRecipe_duplicateStepNumber_shouldThrowStepNumberExists() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeRequest request = validRequest().steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(flour("100")), null),
                step(1, RecipeStepType.COOKING, 25, List.of(flour("100")), null))).build();
        assertThatThrownBy(() -> create(request)).hasMessage("Step number already exists in recipe");
        verify(repository, never()).save(any());
    }

    // UTCID08
    @Test
    void createRecipe_prepTimeMismatch_shouldThrowDurationMismatch() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeRequest request = validRequest().prepTimeMinutes(15).build();
        assertThatThrownBy(() -> create(request)).hasMessageStartingWith("Total durationMinutes of PREPARATION steps");
        verify(repository, never()).save(any());
    }

    // UTCID09
    @Test
    void createRecipe_stepsUseLessThanRecipe_shouldThrowQuantityMismatch() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeRequest request = validRequest().steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(flour("100")), null),
                step(2, RecipeStepType.COOKING, 25, List.of(flour("50")), null))).build();
        assertCode(() -> create(request), RecipeErrorCode.STEP_QUANTITY_MISMATCH);
        verify(repository, never()).save(any());
    }

    // UTCID10
    @Test
    void createRecipe_stepIngredientNotInRecipe_shouldThrowItemNotInRecipe() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        IngredientEmbeddedRequest sugar = IngredientEmbeddedRequest.builder().ingredientId(sugarId)
                .quantity(BigDecimal.TEN).unitId(gramId).build();
        RecipeRequest request = validRequest().steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(flour("200"), sugar), null),
                step(2, RecipeStepType.COOKING, 25, null, null))).build();
        assertCode(() -> create(request), RecipeErrorCode.STEP_ITEM_NOT_IN_RECIPE);
        verify(repository, never()).save(any());
    }

    // UTCID11
    @Test
    void createRecipe_sameIngredientTwice_shouldThrowDuplicateItemIds() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeRequest request = validRequest().ingredients(List.of(flour("100"), flour("100"))).build();
        assertCode(() -> create(request), RecipeErrorCode.DUPLICATE_ITEM_IDS);
        verify(repository, never()).save(any());
    }

    // UTCID12
    @Test
    void createRecipe_unknownUnit_shouldThrowUnitNotFound() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        IngredientEmbeddedRequest unknownUnit = IngredientEmbeddedRequest.builder().ingredientId(flourId)
                .quantity(new BigDecimal("200")).unitId(UUID.randomUUID()).build();
        assertCode(() -> create(validRequest().ingredients(List.of(unknownUnit)).build()), MeasurementUnitErrorCode.UNIT_NOT_FOUND);
    }

    // UTCID13
    @Test
    void createRecipe_unknownTool_shouldThrowToolNotFound() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        when(toolRepository.findById(bowlId)).thenReturn(Optional.empty());
        assertCode(() -> create(validRequest().build()), RecipeCatalogErrorCode.TOOL_NOT_FOUND);
    }

    // UTCID14
    @Test
    void createRecipe_duplicateImageIds_shouldThrowDuplicates() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        Media image = media(MediaType.IMAGE, MediaStatus.TEMP);
        assertThatThrownBy(() -> create(validRequest().imageIds(List.of(image.getId(), image.getId())).build()))
                .isInstanceOf(AppException.class).hasMessage("Media IDs cannot contain duplicates");
        verify(repository, never()).save(any());
    }

    // UTCID15
    @Test
    void createRecipe_imageAttachedElsewhere_shouldThrowAlreadyAttached() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        Media image = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        assertThatThrownBy(() -> create(validRequest().imageIds(List.of(image.getId())).build()))
                .isInstanceOf(AppException.class).hasMessageContaining("is already attached to another resource");
    }

    private UUID publishedUnit(String name) {
        UUID id = UUID.randomUUID();
        when(unitRepository.findById(id)).thenReturn(Optional.of(MeasurementUnit.builder().id(id).name(name).build()));
        return id;
    }

    private IngredientEmbeddedRequest flourIn(String qty, UUID unitId) {
        return IngredientEmbeddedRequest.builder().ingredientId(flourId).quantity(new BigDecimal(qty)).unitId(unitId).build();
    }

    // UTCID16
    @Test
    void createRecipe_stepsInGramAndKilogram_shouldConvertToRecipeUnit() {
        // Recipe line in kg, steps in g and kg: steps are converted into kg before the totals are compared.
        TestAuth.login(userA, "ROLE_CUSTOMER");
        UUID kgId = publishedUnit("kg");
        IngredientEmbeddedRequest inGrams = flour("100");
        IngredientEmbeddedRequest inKilos = flourIn("0.1", kgId);
        RecipeRequest request = validRequest().ingredients(List.of(flourIn("0.2", kgId))).steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(inGrams), List.of(bowl("1"))),
                step(2, RecipeStepType.COOKING, 25, List.of(inKilos), null))).build();
        create(request);
        assertThat(inGrams.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(inGrams.getUnitId()).isEqualTo(kgId);
        assertThat(inKilos.getQuantity()).isEqualByComparingTo("0.1");
        verify(repository).save(any(Recipe.class));
    }

    // UTCID17
    @Test
    void createRecipe_stepQuantityTooSmallForRecipeUnit_shouldThrowTooSmallForUnit() {
        // 0.5 g is 0.0005 kg: more than 3 decimals, so it is refused instead of rounded.
        TestAuth.login(userA, "ROLE_CUSTOMER");
        UUID kgId = publishedUnit("kg");
        RecipeRequest request = validRequest().ingredients(List.of(flourIn("1", kgId))).steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(flour("0.5")), null),
                step(2, RecipeStepType.COOKING, 25, List.of(flour("999.5")), null))).build();
        assertThatThrownBy(() -> create(request)).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode())
                        .isEqualTo(RecipeErrorCode.STEP_QUANTITY_TOO_SMALL_FOR_UNIT))
                .hasMessage("Quantity 0.5 g in step 1 is too small for the recipe unit kg (0.0005 kg has more than "
                        + "3 decimals); use g for this ingredient in the recipe");
        verify(repository, never()).save(any());
    }

    // UTCID18
    @Test
    void createRecipe_stepUnitNotConvertible_shouldThrowUnitNotConvertible() {
        // g and ml are never converted (density differs per ingredient).
        TestAuth.login(userA, "ROLE_CUSTOMER");
        UUID mlId = publishedUnit("ml");
        RecipeRequest request = validRequest().steps(List.of(
                step(1, RecipeStepType.PREPARATION, 10, List.of(flourIn("200", mlId)), null),
                step(2, RecipeStepType.COOKING, 25, null, null))).build();
        assertCode(() -> create(request), RecipeErrorCode.STEP_UNIT_NOT_CONVERTIBLE);
        verify(repository, never()).save(any());
    }

    private Media oldVideo;
    private Media oldImage1;
    private Media oldImage2;

    private Recipe existingForUpdate(RecipeStatus status) {
        Recipe recipe = stored(status, userA);
        oldVideo = media(MediaType.VIDEO, MediaStatus.ATTACHED);
        oldImage1 = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        oldImage2 = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        recipe.setMedia(oldVideo);
        when(recipeImageRepository.findMediaIdsByRecipeId(recipe.getId())).thenReturn(List.of(oldImage1.getId(), oldImage2.getId()));
        when(recipeStepImageRepository.findMediaIdsByRecipeId(recipe.getId())).thenReturn(List.of());
        List<RecipeStep> steps = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            steps.add(RecipeStep.builder().id(UUID.randomUUID()).stepNumber(i).build());
        }
        when(recipeStepRepository.findByRecipe_IdOrderByStepNumberAsc(recipe.getId())).thenReturn(steps);
        return recipe;
    }

    private RecipeRequest.RecipeRequestBuilder updateRequest(RecipeStatus status) {
        return RecipeRequest.builder().categoryId(categoryId).title("Bánh flan mới").difficulty(DifficultyEnum.MEDIUM)
                .recipeStatus(status).videoId(oldVideo.getId()).imageIds(List.of(oldImage1.getId(), oldImage2.getId()));
    }

    // UTCID01
    @Test
    void updateRecipe_ownDraft_shouldReplaceStepsAndImages() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeResponse response = service.update(recipe.getId(), updateRequest(RecipeStatus.DRAFT).build());
        assertThat(response.getTitle()).isEqualTo("Bánh flan mới");
        assertThat(response.getPublishedAt()).isNull();
        verify(recipeStepRepository).deleteAll(anyList());
        verify(recipeImageRepository).saveAll(anyList());
    }

    // UTCID02
    @Test
    void updateRecipe_draftToPublished_shouldSetPublishedAt() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeResponse response = service.update(recipe.getId(), updateRequest(RecipeStatus.PUBLISHED).build());
        assertThat(response.getPublishedAt()).isNotNull();
        assertThat(response.getRecipeStatus()).isEqualTo(RecipeStatus.PUBLISHED);
    }

    // UTCID03
    @Test
    void updateRecipe_replacedImage_shouldAttachNewAndDeleteOld() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        Media newImage = media(MediaType.IMAGE, MediaStatus.TEMP);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        service.update(recipe.getId(), updateRequest(RecipeStatus.DRAFT)
                .imageIds(List.of(oldImage1.getId(), newImage.getId())).build());
        assertThat(oldImage2.getStatus()).isEqualTo(MediaStatus.DELETING);
        assertThat(newImage.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(oldImage2.getId());
    }

    // UTCID04
    @Test
    void updateRecipe_publishedRecipeByStaff_shouldKeepPublishedAt() {
        Recipe recipe = existingForUpdate(RecipeStatus.PUBLISHED);
        LocalDateTime publishedAt = LocalDateTime.of(2026, 1, 1, 8, 0);
        recipe.setPublishedAt(publishedAt);
        TestAuth.login(userB, "ROLE_STAFF");
        RecipeResponse response = service.update(recipe.getId(), updateRequest(RecipeStatus.PUBLISHED).build());
        assertThat(response.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(response.getTitle()).isEqualTo("Bánh flan mới");
    }

    // UTCID05
    @Test
    void updateRecipe_draftToPersonal_shouldClearPublishedAt() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeResponse response = service.update(recipe.getId(), updateRequest(RecipeStatus.PERSONAL).build());
        assertThat(response.getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
        assertThat(response.getPublishedAt()).isNull();
    }

    // UTCID06
    @Test
    void updateRecipe_unknownId_shouldThrowRecipeNotFound() {
        existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> service.update(UUID.randomUUID(), updateRequest(RecipeStatus.DRAFT).build()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(repository, never()).save(any());
    }

    // UTCID07
    @Test
    void updateRecipe_recipeOfAnotherCustomer_shouldThrowAccessDenied() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userB, "ROLE_CUSTOMER");
        assertCode(() -> service.update(recipe.getId(), updateRequest(RecipeStatus.DRAFT).build()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        verify(repository, never()).save(any());
    }

    // UTCID08
    @Test
    void updateRecipe_personalRecipeByStaff_shouldThrowAccessDenied() {
        Recipe recipe = existingForUpdate(RecipeStatus.PERSONAL);
        TestAuth.login(userB, "ROLE_STAFF");
        assertCode(() -> service.update(recipe.getId(), updateRequest(RecipeStatus.PERSONAL).build()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        verify(repository, never()).save(any());
    }

    // UTCID09
    @Test
    void updateRecipe_staffSettingPersonal_shouldThrowPersonalStatusLocked() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userB, "ROLE_STAFF");
        assertCode(() -> service.update(recipe.getId(), updateRequest(RecipeStatus.PERSONAL).build()), RecipeErrorCode.PERSONAL_STATUS_LOCKED);
        verify(repository, never()).save(any());
    }

    // UTCID10
    @Test
    void updateRecipe_unknownCategory_shouldThrowCategoryNotFound() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> service.update(recipe.getId(), updateRequest(RecipeStatus.DRAFT).categoryId(UUID.randomUUID()).build()),
                RecipeCatalogErrorCode.CATEGORY_NOT_FOUND);
        verify(repository, never()).save(any());
    }

    // UTCID11
    @Test
    void updateRecipe_imageAttachedElsewhere_shouldThrowAlreadyAttached() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        Media foreign = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertThatThrownBy(() -> service.update(recipe.getId(), updateRequest(RecipeStatus.DRAFT)
                .imageIds(List.of(oldImage1.getId(), foreign.getId())).build()))
                .isInstanceOf(AppException.class).hasMessageContaining("is already attached to another resource");
    }

    // UTCID12
    @Test
    void updateRecipe_stepNumberWithGap_shouldThrowNotContinuous() {
        Recipe recipe = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        RecipeRequest request = updateRequest(RecipeStatus.DRAFT).steps(List.of(
                step(1, RecipeStepType.COOKING, null, null, null),
                step(2, RecipeStepType.COOKING, null, null, null),
                step(4, RecipeStepType.COOKING, null, null, null))).build();
        assertThatThrownBy(() -> service.update(recipe.getId(), request)).hasMessage("Step number must be continuous starting from 1");
        verify(repository, never()).save(any());
    }

    private static final String DELETE_RECIPE_ROW = "delete from Recipe x where x.id = :recipeId";

    @Test
    void updateRecipeStatus_managerHidesPublishedRecipe_shouldNotDeleteRows() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_MANAGER");
        RecipeResponse response = service.updateStatus(recipe.getId(), RecipeStatus.HIDDEN);
        assertThat(response.getRecipeStatus()).isEqualTo(RecipeStatus.HIDDEN);
        assertThat(recipe.getRecipeStatus()).isEqualTo(RecipeStatus.HIDDEN);
        verify(repository).save(recipe);
        assertThat(executedStatements).isEmpty();
    }

    @Test
    void updateRecipeStatus_bakerStaffPublishesDraft_shouldSetPublishedAt() {
        Recipe recipe = stored(RecipeStatus.DRAFT, userA);
        TestAuth.login(userB, "ROLE_BAKER_STAFF");
        service.updateStatus(recipe.getId(), RecipeStatus.PUBLISHED);
        assertThat(recipe.getRecipeStatus()).isEqualTo(RecipeStatus.PUBLISHED);
        assertThat(recipe.getPublishedAt()).isNotNull();
    }

    @Test
    void updateRecipeStatus_adminMovesHiddenToDraft_shouldChangeStatus() {
        Recipe recipe = stored(RecipeStatus.HIDDEN, userA);
        TestAuth.login(userB, "ROLE_ADMIN");
        service.updateStatus(recipe.getId(), RecipeStatus.DRAFT);
        assertThat(recipe.getRecipeStatus()).isEqualTo(RecipeStatus.DRAFT);
    }

    @Test
    void updateRecipeStatus_sameStatus_shouldNotSave() {
        Recipe recipe = stored(RecipeStatus.HIDDEN, userA);
        TestAuth.login(userB, "ROLE_ADMIN");
        assertThat(service.updateStatus(recipe.getId(), RecipeStatus.HIDDEN).getRecipeStatus())
                .isEqualTo(RecipeStatus.HIDDEN);
        verify(repository, never()).save(any());
    }

    @Test
    void updateRecipeStatus_toPersonal_shouldThrowInvalidStatus() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_MANAGER");
        assertCode(() -> service.updateStatus(recipe.getId(), RecipeStatus.PERSONAL), RecipeErrorCode.INVALID_RECIPE_STATUS);
        assertThat(recipe.getRecipeStatus()).isEqualTo(RecipeStatus.PUBLISHED);
        verify(repository, never()).save(any());
    }

    @Test
    void updateRecipeStatus_personalRecipe_shouldThrowAccessDenied() {
        Recipe personal = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userB, "ROLE_BAKER_STAFF");
        assertCode(() -> service.updateStatus(personal.getId(), RecipeStatus.PUBLISHED), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertThat(personal.getRecipeStatus()).isEqualTo(RecipeStatus.PERSONAL);
        verify(repository, never()).save(any());
    }

    @Test
    void updateRecipeStatus_customerOrStaff_shouldThrowAccessDenied() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> service.updateStatus(recipe.getId(), RecipeStatus.HIDDEN), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        TestAuth.login(userB, "ROLE_STAFF");
        assertCode(() -> service.updateStatus(recipe.getId(), RecipeStatus.HIDDEN), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertThat(recipe.getRecipeStatus()).isEqualTo(RecipeStatus.PUBLISHED);
        verify(repository, never()).save(any());
    }

    @Test
    void updateRecipeStatus_unknownId_shouldThrowRecipeNotFound() {
        TestAuth.login(userB, "ROLE_ADMIN");
        assertCode(() -> service.updateStatus(UUID.randomUUID(), RecipeStatus.HIDDEN), RecipeErrorCode.RECIPE_NOT_FOUND);
    }

    // UTCID01
    @Test
    void hardDeleteRecipe_ownPersonalRecipe_shouldDeleteRecipeRowsLast() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        service.hardDelete(recipe.getId());
        assertThat(executedStatements).last().isEqualTo(DELETE_RECIPE_ROW);
        verify(bulkQuery, atLeastOnce()).setParameter("recipeId", recipe.getId());
        verify(repository, never()).save(any());
    }

    @Test
    void hardDeleteRecipe_anyRecipe_shouldPublishDeletingEventFirst() {
        // Listeners in other modules (extraction discrepancies, video renders) must run before
        // RecipeIngredient / Recipe rows are deleted, or their foreign keys would block the delete.
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        service.hardDelete(recipe.getId());
        String event = "EVENT " + new RecipeDeletingEvent(recipe.getId());
        assertThat(executedStatements).first().isEqualTo(event);
        assertThat(executedStatements).filteredOn(s -> s.startsWith("EVENT")).hasSize(1);
        assertThat(executedStatements).noneMatch(s -> s.contains("RecipeExtractionDiscrepancy") || s.contains("RecipeVideoRender"));
    }

    // UTCID02
    @Test
    void hardDeleteRecipe_publishedRecipeByAdmin_shouldDeleteIt() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_ADMIN");
        service.hardDelete(recipe.getId());
        assertThat(executedStatements).contains(DELETE_RECIPE_ROW);
    }

    // UTCID03
    @Test
    void hardDeleteRecipe_personalRecipeByBakerStaff_shouldDeleteIt() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userB, "ROLE_BAKER_STAFF");
        service.hardDelete(recipe.getId());
        assertThat(executedStatements).contains(DELETE_RECIPE_ROW);
    }

    // UTCID04
    @Test
    void hardDeleteRecipe_unknownId_shouldThrowRecipeNotFound() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> service.hardDelete(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_FOUND);
        assertThat(executedStatements).isEmpty();
    }

    // UTCID05
    @Test
    void hardDeleteRecipe_ownPublishedRecipeByCustomer_shouldThrowAccessDenied() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        assertCode(() -> service.hardDelete(recipe.getId()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertThat(executedStatements).isEmpty();
    }

    // UTCID06
    @Test
    void hardDeleteRecipe_personalRecipeOfAnotherCustomer_shouldThrowRecipeNotFound() {
        Recipe recipe = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userB, "ROLE_CUSTOMER");
        assertCode(() -> service.hardDelete(recipe.getId()), RecipeErrorCode.RECIPE_NOT_FOUND);
        assertThat(executedStatements).isEmpty();
    }

    // UTCID07
    @Test
    void hardDeleteRecipe_publishedRecipeByStaff_shouldThrowAccessDenied() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_STAFF");
        assertCode(() -> service.hardDelete(recipe.getId()), RecipeErrorCode.RECIPE_ACCESS_DENIED);
        assertThat(executedStatements).isEmpty();
    }

    // UTCID08
    @Test
    void hardDeleteRecipe_recipeWithMedia_shouldDeleteMediaAfterCommit() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        Media video = media(MediaType.VIDEO, MediaStatus.ATTACHED);
        Media image = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        Media stepImage = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        recipe.setMedia(video);
        when(recipeImageRepository.findMediaIdsByRecipeId(recipe.getId())).thenReturn(List.of(image.getId()));
        when(recipeStepImageRepository.findMediaIdsByRecipeId(recipe.getId())).thenReturn(List.of(stepImage.getId()));
        TestAuth.login(userB, "ROLE_MANAGER");
        service.hardDelete(recipe.getId());
        assertThat(List.of(video, image, stepImage)).allSatisfy(m -> assertThat(m.getStatus()).isEqualTo(MediaStatus.DELETING));
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(video.getId());
        verify(cleanupService).deleteIfTempOrDeleting(image.getId());
        verify(cleanupService).deleteIfTempOrDeleting(stepImage.getId());
    }

    private final CriteriaBuilder cb = mock(CriteriaBuilder.class);

    private PageResponse<RecipeSummaryResponse> search(UUID user, UUID category, String keyword, DifficultyEnum difficulty,
                                                RecipeStatus status, int resultCount) {
        return search(user, category, keyword, difficulty, status, false, resultCount);
    }

    private CriteriaQuery<?> lastQuery;
    private List<Recipe> lastRecipes;

    private PageResponse<RecipeSummaryResponse> search(UUID user, UUID category, String keyword, DifficultyEnum difficulty,
                                                RecipeStatus status, boolean excludeMyAllergens, int resultCount) {
        return search(user, category, keyword, difficulty, status, excludeMyAllergens, false, resultCount);
    }

    private PageResponse<RecipeSummaryResponse> search(UUID user, UUID category, String keyword, DifficultyEnum difficulty,
                                                RecipeStatus status, boolean excludeMyAllergens, boolean vegetarianOnly,
                                                int resultCount) {
        List<Recipe> recipes = new ArrayList<>();
        for (int i = 0; i < resultCount; i++) {
            recipes.add(Recipe.builder().id(UUID.randomUUID()).title("R" + i).user(User.builder().userId(userA).build()).build());
        }
        Pageable pageable = PageRequest.of(0, 10);
        Page<Recipe> page = new PageImpl<>(recipes, pageable, resultCount);
        ArgumentCaptor<Specification> spec = ArgumentCaptor.forClass(Specification.class);
        when(repository.findAll(spec.capture(), eq(pageable))).thenReturn(page);
        when(userSummaryService.getSummaries(any())).thenReturn(Map.of(userA, summaryA));
        lastRecipes = recipes;
        PageResponse<RecipeSummaryResponse> result = service.search(user, category, keyword, difficulty, status, excludeMyAllergens, vegetarianOnly, pageable);
        Root<Recipe> root = mock(Root.class, RETURNS_DEEP_STUBS);
        when(cb.lower(any())).thenReturn(mock(Expression.class));
        lastQuery = mock(CriteriaQuery.class, RETURNS_DEEP_STUBS);
        spec.getValue().toPredicate(root, lastQuery, cb);
        return result;
    }

    // UTCID01
    @Test
    void searchRecipes_adminWithoutFilters_shouldReturnEveryRecipe() {
        TestAuth.login(userB, "ROLE_ADMIN");
        PageResponse<RecipeSummaryResponse> result = search(null, null, null, null, null, 5);
        assertThat(result.getContent()).hasSize(5);
        assertThat(result.getTotalElements()).isEqualTo(5);
        assertThat(result.getTotalPages()).isEqualTo(1);
        assertThat(result.getCurrentPage()).isZero();
        assertThat(result.getContent()).allSatisfy(r -> assertThat(r.getUser()).isEqualTo(summaryA));
        verify(cb, never()).equal(any(Expression.class), any(Object.class));
        verify(cb, never()).like(any(), anyString());
    }

    @Test
    void searchRecipes_customer_shouldSeePublishedOrOwnPersonal() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        search(null, null, null, null, null, 1);
        verify(cb).equal(any(Expression.class), eq(RecipeStatus.PUBLISHED));
        verify(cb).equal(any(Expression.class), eq(RecipeStatus.PERSONAL));
        verify(cb).equal(any(Expression.class), eq(userA));
        verify(cb).or(any(), any());
    }

    @Test
    void searchRecipes_anonymous_shouldSeeOnlyPublished() {
        search(null, null, null, null, null, 1);
        verify(cb).equal(any(Expression.class), eq(RecipeStatus.PUBLISHED));
        verify(cb, never()).equal(any(Expression.class), eq(RecipeStatus.PERSONAL));
        verify(cb, never()).or(any(), any());
    }

    @Test
    void searchRecipes_personalRecipesOfAnotherUser_shouldStillFilterByCurrentUser() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        search(userB, null, null, null, RecipeStatus.PERSONAL, 0);
        verify(cb).equal(any(Expression.class), eq(userA));
        verify(cb).equal(any(Expression.class), eq(userB));
    }

    @Test
    void searchRecipes_recipeManager_shouldIncludeHiddenRecipes() {
        TestAuth.login(userB, "ROLE_ADMIN");
        search(null, null, null, null, null, 1);
        verify(cb, never()).notEqual(any(Expression.class), any(Object.class));
    }

    // UTCID02
    @Test
    void searchRecipes_userFilter_shouldFilterByUser() {
        PageResponse<RecipeSummaryResponse> result = search(userA, null, null, null, null, 2);
        assertThat(result.getContent()).hasSize(2);
        verify(cb, times(1)).equal(any(Expression.class), eq(userA));
    }

    // UTCID03
    @Test
    void searchRecipes_categoryFilter_shouldFilterByCategory() {
        PageResponse<RecipeSummaryResponse> result = search(null, categoryId, null, null, null, 3);
        assertThat(result.getContent()).hasSize(3);
        verify(cb, times(1)).equal(any(Expression.class), eq(categoryId));
    }

    // UTCID04
    @Test
    void searchRecipes_keywordWithSpacesAndUppercase_shouldSearchLowercaseTrimmedKeyword() {
        PageResponse<RecipeSummaryResponse> result = search(null, null, "  BÁNH mì ", null, null, 1);
        assertThat(result.getContent()).hasSize(1);
        verify(cb).like(any(), eq("%bánh mì%"));
    }

    // UTCID05
    @Test
    void searchRecipes_difficultyAndStatus_shouldFilterByBoth() {
        TestAuth.login(userB, "ROLE_ADMIN");
        PageResponse<RecipeSummaryResponse> result = search(null, null, null, DifficultyEnum.EASY, RecipeStatus.PUBLISHED, 1);
        assertThat(result.getContent()).hasSize(1);
        verify(cb).equal(any(Expression.class), eq(DifficultyEnum.EASY));
        verify(cb).equal(any(Expression.class), eq(RecipeStatus.PUBLISHED));
    }

    // UTCID06
    @Test
    void searchRecipes_userAndCategoryWithoutMatch_shouldReturnEmptyPage() {
        TestAuth.login(userB, "ROLE_ADMIN");
        PageResponse<RecipeSummaryResponse> result = search(userA, categoryId, null, null, null, 0);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        verify(cb, times(2)).equal(any(Expression.class), any(Object.class));
    }

    // UTCID07
    @Test
    void searchRecipes_emptyKeyword_shouldNotSearchByKeyword() {
        PageResponse<RecipeSummaryResponse> result = search(null, null, "", null, null, 5);
        assertThat(result.getContent()).hasSize(5);
        verify(cb, never()).like(any(), anyString());
    }

    // UTCID09
    @Test
    void searchRecipes_resultPage_shouldLoadStepCountsAndImagesInOneQueryEach() {
        Recipe withData = Recipe.builder().id(UUID.randomUUID()).title("A").user(User.builder().userId(userA).build()).build();
        Recipe empty = Recipe.builder().id(UUID.randomUUID()).title("B").user(User.builder().userId(userA).build()).build();
        Media image = media(MediaType.IMAGE, MediaStatus.ATTACHED);
        Pageable pageable = PageRequest.of(0, 10);
        when(repository.findAll(any(Specification.class), eq(pageable))).thenReturn(new PageImpl<>(List.of(withData, empty), pageable, 2));
        when(userSummaryService.getSummaries(any())).thenReturn(Map.of(userA, summaryA));
        RecipeStepRepository.RecipeStepCount count = mock(RecipeStepRepository.RecipeStepCount.class);
        when(count.getRecipeId()).thenReturn(withData.getId());
        when(count.getTotal()).thenReturn(4L);
        when(recipeStepRepository.countByRecipeIds(anyCollection())).thenReturn(List.of(count));
        when(recipeImageRepository.findByRecipeIdsWithMedia(anyCollection())).thenReturn(List.of(
                RecipeImage.builder().recipe(withData).media(image).sortOrder(1).build()));

        List<RecipeSummaryResponse> content = service.search(null, null, null, null, null, false, false, pageable).getContent();

        assertThat(content.get(0).getStepCount()).isEqualTo(4);
        assertThat(content.get(0).getImageIds()).containsExactly(image.getId());
        assertThat(content.get(1).getStepCount()).isZero();
        assertThat(content.get(1).getImageIds()).isEmpty();
        verify(recipeStepRepository, times(1)).countByRecipeIds(anyCollection());
        verify(recipeImageRepository, times(1)).findByRecipeIdsWithMedia(anyCollection());
    }

    // UTCID08
    @Test
    void searchRecipes_keywordWithoutMatch_shouldReturnEmptyPage() {
        PageResponse<RecipeSummaryResponse> result = search(null, null, "xyz", null, null, 0);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        verify(cb).like(any(), eq("%xyz%"));
        verify(cb, atLeastOnce()).and(any(Predicate[].class));
    }

    // ---- Allergens ----

    private final AllergenResponse gluten = new AllergenResponse(UUID.randomUUID(), "Gluten", null, true);
    private final AllergenResponse milk = new AllergenResponse(UUID.randomUUID(), "Sữa", null, true);

    @Test
    void getRecipeById_customerWithAllergens_shouldWarnAboutMatchingAllergens() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_CUSTOMER");
        when(recipeAllergenService.getByRecipeId(recipe.getId())).thenReturn(List.of(gluten, milk));
        when(recipeAllergenService.currentCustomerAllergenIds()).thenReturn(Set.of(milk.id()));
        RecipeResponse response = service.getById(recipe.getId());
        assertThat(response.getAllergens()).containsExactly(gluten, milk);
        assertThat(response.getMyAllergenWarnings()).containsExactly(milk);
    }

    @Test
    void getRecipeById_noCustomerAllergens_shouldNotWarn() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        when(recipeAllergenService.getByRecipeId(recipe.getId())).thenReturn(List.of(gluten));
        when(recipeAllergenService.currentCustomerAllergenIds()).thenReturn(Set.of());
        RecipeResponse response = service.getById(recipe.getId());
        assertThat(response.getAllergens()).containsExactly(gluten);
        assertThat(response.getMyAllergenWarnings()).isEmpty();
    }

    @Test
    void getRecipeDetail_recipeWithoutAllergens_shouldNotWarn() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        when(recipeAllergenService.getByRecipeId(recipe.getId())).thenReturn(List.of());
        when(recipeAllergenService.currentCustomerAllergenIds()).thenReturn(Set.of(gluten.id()));
        RecipeResponse response = service.getDetail(recipe.getId());
        assertThat(response.getAllergens()).isEmpty();
        assertThat(response.getMyAllergenWarnings()).isEmpty();
    }

    @Test
    void searchRecipes_customerWithAllergens_shouldMarkRecipesContainingThem() {
        TestAuth.login(userB, "ROLE_CUSTOMER");
        when(recipeAllergenService.currentCustomerAllergenIds()).thenReturn(Set.of(milk.id()));
        when(recipeAllergenService.getAllergenIdsByRecipeIds(anyCollection())).thenAnswer(inv -> {
            List<UUID> ids = new ArrayList<>((Collection<UUID>) inv.getArgument(0));
            return Map.of(ids.get(0), Set.of(gluten.id(), milk.id()), ids.get(1), Set.of(gluten.id()));
        });
        List<RecipeSummaryResponse> content = search(null, null, null, null, null, 3).getContent();
        assertThat(content).extracting(RecipeSummaryResponse::isContainsMyAllergens).containsExactly(true, false, false);
        verify(lastQuery, never()).subquery(any(Class.class));
    }

    @Test
    void searchRecipes_noCustomerAllergens_shouldSkipAllergenLookup() {
        when(recipeAllergenService.currentCustomerAllergenIds()).thenReturn(Set.of());
        List<RecipeSummaryResponse> content = search(null, null, null, null, null, true, 2).getContent();
        assertThat(content).noneMatch(RecipeSummaryResponse::isContainsMyAllergens);
        verify(recipeAllergenService, never()).getAllergenIdsByRecipeIds(any());
        verify(lastQuery, never()).subquery(any(Class.class));
    }

    @Test
    void searchRecipes_excludeMyAllergens_shouldAddNotExistsFilter() {
        TestAuth.login(userB, "ROLE_CUSTOMER");
        Set<UUID> mine = Set.of(milk.id());
        when(recipeAllergenService.currentCustomerAllergenIds()).thenReturn(mine);
        when(recipeAllergenService.getAllergenIdsByRecipeIds(anyCollection())).thenReturn(Map.of());
        search(null, null, null, null, null, true, 1);
        Subquery<Integer> subquery = (Subquery<Integer>) lastQuery.subquery(Integer.class);
        verify(subquery.from(IngredientAllergen.class).get("allergenId")).in(mine);
        verify(cb).exists(subquery);
        verify(cb).not(any());
    }

    // ---- Vegetarian ----

    @Test
    void searchRecipes_vegetarianOnly_shouldNeedIngredientsAndNoNonVegetarianOne() {
        when(recipeDietService.getStatusByRecipeIds(anyCollection())).thenReturn(Map.of());
        search(null, null, null, null, null, false, true, 1);
        verify(cb).notEqual(any(Expression.class), eq(VegetarianStatus.VEGETARIAN));
        verify(cb, times(2)).exists(any());
        verify(cb).not(any());
    }

    @Test
    void searchRecipes_vegetarianOnlyFalse_shouldMarkStatusWithoutFiltering() {
        when(recipeDietService.getStatusByRecipeIds(anyCollection())).thenAnswer(inv -> {
            List<UUID> ids = new ArrayList<>((Collection<UUID>) inv.getArgument(0));
            return Map.of(ids.get(0), VegetarianStatus.VEGETARIAN, ids.get(1), VegetarianStatus.NON_VEGETARIAN,
                    ids.get(2), VegetarianStatus.UNKNOWN);
        });
        List<RecipeSummaryResponse> content = search(null, null, null, null, null, 3).getContent();
        assertThat(content).extracting(RecipeSummaryResponse::getVegetarianStatus)
                .containsExactly(VegetarianStatus.VEGETARIAN, VegetarianStatus.NON_VEGETARIAN, VegetarianStatus.UNKNOWN);
        verify(cb, never()).notEqual(any(Expression.class), any(Object.class));
    }

    @Test
    void getRecipeById_anyRecipe_shouldShowVegetarianStatusFromIngredients() {
        Recipe recipe = stored(RecipeStatus.PUBLISHED, userA);
        when(recipeDietService.getStatusByRecipeId(recipe.getId())).thenReturn(VegetarianStatus.NON_VEGETARIAN);

        assertThat(service.getById(recipe.getId()).getVegetarianStatus()).isEqualTo(VegetarianStatus.NON_VEGETARIAN);
        verify(recipeDietService).getStatusByRecipeId(recipe.getId());
    }

    // ---------- recommendations are rebuilt when a published recipe changes ----------

    @Test
    void updateRecipeStatus_publishingOrHiding_shouldPublishRecommendationEvent() {
        Recipe draft = stored(RecipeStatus.DRAFT, userA);
        TestAuth.login(userB, "ROLE_BAKER_STAFF");
        service.updateStatus(draft.getId(), RecipeStatus.PUBLISHED);
        service.updateStatus(draft.getId(), RecipeStatus.HIDDEN);
        verify(eventPublisher, times(2)).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void updateRecipeStatus_notTouchingPublished_shouldNotPublishRecommendationEvent() {
        Recipe hidden = stored(RecipeStatus.HIDDEN, userA);
        TestAuth.login(userB, "ROLE_ADMIN");
        service.updateStatus(hidden.getId(), RecipeStatus.DRAFT);
        service.updateStatus(hidden.getId(), RecipeStatus.DRAFT);
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void createRecipe_publishedOnly_shouldPublishRecommendationEvent() {
        TestAuth.login(userA, "ROLE_CUSTOMER");
        create(validRequest().recipeStatus(RecipeStatus.DRAFT).build());
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));
        create(validRequest().recipeStatus(RecipeStatus.PUBLISHED).build());
        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void updateRecipe_publishedOnly_shouldPublishRecommendationEvent() {
        Recipe draft = existingForUpdate(RecipeStatus.DRAFT);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        service.update(draft.getId(), updateRequest(RecipeStatus.DRAFT).build());
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));

        Recipe published = existingForUpdate(RecipeStatus.PUBLISHED);
        TestAuth.login(userB, "ROLE_STAFF");
        service.update(published.getId(), updateRequest(RecipeStatus.PUBLISHED).build());
        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    @Test
    void hardDeleteRecipe_publishedOnly_shouldPublishRecommendationEvent() {
        Recipe personal = stored(RecipeStatus.PERSONAL, userA);
        TestAuth.login(userA, "ROLE_CUSTOMER");
        service.hardDelete(personal.getId());
        verify(eventPublisher, never()).publishEvent(any(RecommendationDataChangedEvent.class));

        Recipe published = stored(RecipeStatus.PUBLISHED, userA);
        TestAuth.login(userB, "ROLE_ADMIN");
        service.hardDelete(published.getId());
        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }
}
