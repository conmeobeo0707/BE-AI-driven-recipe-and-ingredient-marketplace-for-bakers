package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.recipe.service.RecipeDietService;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergen;
import com.manhnv.capstonebakerai.allergen.service.RecipeAllergenService;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.recipe.helper.RecipeDeletionHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeMediaHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepDurationHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import com.manhnv.capstonebakerai.recipe.helper.RecipeUnitConversionHelper;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.recipe.dto.request.IngredientEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepEmbeddedRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.ToolEmbeddedRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeSummaryResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeMapper;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeService;
import com.manhnv.capstonebakerai.user.dto.UserSummaryResponse;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RecipeServiceImpl implements RecipeService {

    private final RecipeRepository repository;
    private final UserRepository userRepository;
    private final RecipeCategoryRepository categoryRepository;
    private final CatalogItemResolver catalogItemResolver;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final RecipeToolRepository recipeToolRepository;
    private final RecipeStepRepository recipeStepRepository;
    private final RecipeImageRepository recipeImageRepository;
    private final RecipeStepImageRepository recipeStepImageRepository;
    private final RecipeMediaHelper mediaHelper;
    private final RecipeStepResourceHelper stepResourceHelper;
    private final RecipeStepDurationHelper durationHelper;
    private final UserSummaryService userSummaryService;
    private final RecipeDeletionHelper deletionHelper;
    private final RecipeAllergenService recipeAllergenService;
    private final RecipeDietService recipeDietService;
    private final ApplicationEventPublisher eventPublisher;
    private final RecipeUnitConversionHelper unitConversionHelper;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional
    public RecipeResponse getById(UUID id) {
        Recipe entity = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        ensureCanView(entity);
        if (hasAnyRole(CUSTOMER_ROLES)) {
            repository.incrementViewCount(id);
        }
        return enrich(RecipeMapper.toDTO(entity), entity);
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeResponse getDetail(UUID id) {
        Recipe entity = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        return enrich(RecipeMapper.toDTO(entity), entity);
    }

    private static final Set<String> INTERNAL_ROLES =
            Set.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_STAFF", "ROLE_BAKER_STAFF");

    private static boolean isOwner(Recipe recipe) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (recipe.getUser() == null || auth == null || !(auth.getPrincipal() instanceof Jwt)) {
            return false;
        }
        return recipe.getUser().getUserId().equals(SecurityUtils.getCurrentUserId());
    }

    private static final Set<String> RECIPE_MANAGER_ROLES =
            Set.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_BAKER_STAFF");

    private static final Set<String> CUSTOMER_ROLES = Set.of("ROLE_CUSTOMER");

    private static boolean hasAnyRole(Set<String> roles) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> roles.contains(a.getAuthority()));
    }

    private static boolean isInternalStaff() {
        return hasAnyRole(INTERNAL_ROLES);
    }

    private static void ensureCanDelete(Recipe recipe) {
        if (hasAnyRole(RECIPE_MANAGER_ROLES)) {
            return;
        }
        ensureCanView(recipe);
        if (recipe.getRecipeStatus() != RecipeStatus.PERSONAL || !isOwner(recipe)) {
            throw new AppException(RecipeErrorCode.RECIPE_ACCESS_DENIED);
        }
    }

    private static void ensureCanView(Recipe recipe) {
        if (recipe.getRecipeStatus() == RecipeStatus.PERSONAL && !isOwner(recipe)) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_FOUND);
        }
        if ((recipe.getRecipeStatus() == RecipeStatus.HIDDEN || recipe.getRecipeStatus() == RecipeStatus.DRAFT)
                && !hasAnyRole(RECIPE_MANAGER_ROLES)) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_FOUND);
        }
    }

    private static void ensureCanModify(Recipe recipe) {
        if (isOwner(recipe)) {
            return;
        }
        if (recipe.getRecipeStatus() == RecipeStatus.PERSONAL || !isInternalStaff()) {
            throw new AppException(RecipeErrorCode.RECIPE_ACCESS_DENIED);
        }
    }

    private RecipeResponse enrich(RecipeResponse response, Recipe entity) {
        UUID userId = entity.getUser() != null ? entity.getUser().getUserId() : null;
        response.setUser(userSummaryService.getSummary(userId));
        List<AllergenResponse> allergens = recipeAllergenService.getByRecipeId(entity.getId());
        Set<UUID> myAllergenIds = recipeAllergenService.currentCustomerAllergenIds();
        response.setAllergens(allergens);
        response.setMyAllergenWarnings(allergens.stream()
                .filter(allergen -> myAllergenIds.contains(allergen.id()))
                .toList());
        response.setVegetarianStatus(recipeDietService.getStatusByRecipeId(entity.getId()));
        return response;
    }

    @Override
    @Transactional
    public RecipeResponse create(RecipeRequest request) {
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.USER_NOT_FOUND));

        RecipeCategory category = request.getCategoryId() == null ? null
                : categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new AppException(RecipeCatalogErrorCode.CATEGORY_NOT_FOUND));

        mediaHelper.validateContinuousStepNumbers(nullToEmpty(request.getSteps()).stream()
                .map(RecipeStepEmbeddedRequest::getStepNumber)
                .toList());
        durationHelper.validateEmbeddedSteps(request.getPrepTimeMinutes(), request.getCookTimeMinutes(), request.getSteps());
        // Steps may use another unit (5 g against a 1 kg line): bring them into the recipe line's unit first.
        unitConversionHelper.convertStepUnitsToRecipeUnits(request.getIngredients(), request.getSteps());
        stepResourceHelper.validateEmbeddedRecipe(request.getIngredients(), request.getTools(), request.getSteps());

        List<UUID> requestedMediaIdList = collectRequestedMediaIds(request);
        mediaHelper.validateUniqueMediaIds(requestedMediaIdList);
        Set<UUID> requestedMediaIds = new HashSet<>(requestedMediaIdList);
        Map<UUID, Media> mediaById = mediaHelper.loadMediaMap(requestedMediaIds);
        Set<UUID> noCurrentlyAttachedMedia = Set.of();

        Recipe recipe = RecipeMapper.toEntity(request);
        if (request.getVideoId() != null) {
            recipe.setMedia(mediaHelper.resolveMedia(request.getVideoId(), MediaType.VIDEO, mediaById, noCurrentlyAttachedMedia));
        }
        recipe.setUser(user);
        recipe.setRecipeCategory(category);
        if (recipe.getRecipeStatus() == RecipeStatus.PUBLISHED) {
            recipe.setPublishedAt(LocalDateTime.now());
        }

        Recipe savedRecipe = repository.save(recipe);
        UUID recipeId = savedRecipe.getId();
        publishIfPublished(savedRecipe.getRecipeStatus());

        if (request.getImageIds() != null) {
            saveRecipeImages(savedRecipe, request.getImageIds(), mediaById, noCurrentlyAttachedMedia);
        }

        Map<UUID, RecipeTool> recipeToolsByToolId = byToolId(saveRecipeTools(savedRecipe, nullToEmpty(request.getTools())));
        Map<UUID, RecipeIngredient> recipeIngredientsByIngredientId =
                byIngredientId(saveRecipeIngredients(savedRecipe, nullToEmpty(request.getIngredients())));

        if (request.getSteps() != null) {
            List<RecipeStep> steps = request.getSteps().stream().map(stepRequest -> {
                RecipeStep step = new RecipeStep();
                step.setStepNumber(stepRequest.getStepNumber());
                step.setInstruction(stepRequest.getInstruction());
                step.setDurationMinutes(stepRequest.getDurationMinutes());
                step.setNotes(stepRequest.getNotes());
                step.setRecipeStepType(stepRequest.getRecipeStepType());
                step.setRecipe(savedRecipe);
                return step;
            }).collect(Collectors.toList());
            List<RecipeStep> savedSteps = recipeStepRepository.saveAll(steps);
            for (int i = 0; i < savedSteps.size(); i++) {
                RecipeStepEmbeddedRequest stepRequest = request.getSteps().get(i);
                stepResourceHelper.replaceEmbeddedResources(savedSteps.get(i), stepRequest.getIngredients(),
                        stepRequest.getTools(), recipeIngredientsByIngredientId, recipeToolsByToolId);
                List<UUID> imageIds = stepRequest.getImageIds();
                if (imageIds != null) mediaHelper.saveStepImages(savedSteps.get(i), imageIds, mediaById, noCurrentlyAttachedMedia);
            }
        }

        entityManager.flush();
        entityManager.clear();

        Recipe detail = repository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));


        return enrich(RecipeMapper.toDTO(detail), detail);
    }

    @Override
    @Transactional
    public RecipeResponse update(UUID recipeId, RecipeRequest request) {
        Recipe existing = repository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        ensureCanModify(existing);
        RecipeStatus statusBefore = existing.getRecipeStatus();
        if (request.getRecipeStatus() == RecipeStatus.PERSONAL
                && existing.getRecipeStatus() != RecipeStatus.PERSONAL
                && !isOwner(existing)) {
            throw new AppException(RecipeErrorCode.PERSONAL_STATUS_LOCKED);
        }

        List<RecipeStepEmbeddedRequest> steps = nullToEmpty(request.getSteps());
        List<UUID> imageIds = nullToEmpty(request.getImageIds());
        List<com.manhnv.capstonebakerai.recipe.dto.request.ToolEmbeddedRequest> tools = nullToEmpty(request.getTools());
        List<com.manhnv.capstonebakerai.recipe.dto.request.IngredientEmbeddedRequest> ingredients = nullToEmpty(request.getIngredients());

        mediaHelper.validateContinuousStepNumbers(steps.stream()
                .map(RecipeStepEmbeddedRequest::getStepNumber)
                .toList());
        durationHelper.validateEmbeddedSteps(request.getPrepTimeMinutes(), request.getCookTimeMinutes(), steps);
        unitConversionHelper.convertStepUnitsToRecipeUnits(ingredients, steps);
        stepResourceHelper.validateEmbeddedRecipe(ingredients, tools, steps);

        List<RecipeStep> existingSteps = recipeStepRepository.findByRecipe_IdOrderByStepNumberAsc(recipeId);

        Set<UUID> currentlyAttachedMediaIds = new HashSet<>();
        if (existing.getMedia() != null) currentlyAttachedMediaIds.add(existing.getMedia().getId());
        currentlyAttachedMediaIds.addAll(recipeImageRepository.findMediaIdsByRecipeId(recipeId));
        currentlyAttachedMediaIds.addAll(recipeStepImageRepository.findMediaIdsByRecipeId(recipeId));

        List<UUID> requestedMediaIdList = collectRequestedMediaIds(request.getVideoId(), imageIds, steps);
        mediaHelper.validateUniqueMediaIds(requestedMediaIdList);
        Set<UUID> allMediaIds = new HashSet<>(currentlyAttachedMediaIds);
        allMediaIds.addAll(requestedMediaIdList);
        Map<UUID, Media> mediaById = mediaHelper.loadMediaMap(allMediaIds);

        Set<UUID> mediaIdsInUseAfterUpdate = new HashSet<>(requestedMediaIdList);

        RecipeCategory category = request.getCategoryId() == null ? null
                : categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new AppException(RecipeCatalogErrorCode.CATEGORY_NOT_FOUND));
        existing.setRecipeCategory(category);

        existing.setTitle(request.getTitle());
        existing.setDescription(request.getDescription());
        existing.setMedia(request.getVideoId() == null ? null
                : mediaHelper.resolveMedia(request.getVideoId(), MediaType.VIDEO, mediaById, currentlyAttachedMediaIds));
        existing.setDifficulty(request.getDifficulty());
        existing.setPrepTimeMinutes(request.getPrepTimeMinutes());
        existing.setCookTimeMinutes(request.getCookTimeMinutes());
        existing.setServings(request.getServings());
        if (request.getRecipeStatus() == RecipeStatus.PUBLISHED && existing.getRecipeStatus() != RecipeStatus.PUBLISHED) {
            existing.setPublishedAt(LocalDateTime.now());
        }
        existing.setRecipeStatus(request.getRecipeStatus());

        repository.save(existing);
        publishIfPublished(statusBefore, existing.getRecipeStatus());

        recipeImageRepository.deleteByRecipeId(recipeId);
        recipeImageRepository.flush();
        saveRecipeImages(existing, imageIds, mediaById, currentlyAttachedMediaIds);

        if (!existingSteps.isEmpty()) {
            recipeStepImageRepository.deleteByRecipeStepIds(existingSteps.stream().map(RecipeStep::getId).toList());
            recipeStepImageRepository.flush();
            recipeStepRepository.deleteAll(existingSteps);
            recipeStepRepository.flush();
        }

        recipeToolRepository.deleteByRecipe_Id(recipeId);
        recipeToolRepository.flush();
        Map<UUID, RecipeTool> recipeToolsByToolId = byToolId(saveRecipeTools(existing, tools));

        recipeIngredientRepository.deleteByRecipe_Id(recipeId);
        recipeIngredientRepository.flush();
        Map<UUID, RecipeIngredient> recipeIngredientsByIngredientId =
                byIngredientId(saveRecipeIngredients(existing, ingredients));

        if (!steps.isEmpty()) {
            List<RecipeStep> newSteps = steps.stream().map(stepRequest -> {
                RecipeStep newStep = new RecipeStep();
                newStep.setStepNumber(stepRequest.getStepNumber());
                newStep.setInstruction(stepRequest.getInstruction());
                newStep.setDurationMinutes(stepRequest.getDurationMinutes());
                newStep.setNotes(stepRequest.getNotes());
                newStep.setRecipeStepType(stepRequest.getRecipeStepType());
                newStep.setRecipe(existing);
                return newStep;
            }).toList();

            List<RecipeStep> savedSteps = recipeStepRepository.saveAll(newSteps);
            for (int i = 0; i < savedSteps.size(); i++) {
                RecipeStepEmbeddedRequest stepRequest = steps.get(i);
                stepResourceHelper.replaceEmbeddedResources(savedSteps.get(i), stepRequest.getIngredients(),
                        stepRequest.getTools(), recipeIngredientsByIngredientId, recipeToolsByToolId);
                List<UUID> stepImageIds = nullToEmpty(stepRequest.getImageIds());
                mediaHelper.saveStepImages(savedSteps.get(i), stepImageIds, mediaById, currentlyAttachedMediaIds);
            }
        }

        List<Media> detached = new ArrayList<>();
        List<UUID> detachedMediaIds = new ArrayList<>();
        for (UUID oldMediaId : currentlyAttachedMediaIds) {
            if (!mediaIdsInUseAfterUpdate.contains(oldMediaId)) {
                Media m = mediaById.get(oldMediaId);
                if (m != null) {
                    detached.add(m);
                    detachedMediaIds.add(oldMediaId);
                }
            }
        }
        mediaHelper.detachMedia(detached);

        entityManager.flush();
        entityManager.clear();

        mediaHelper.deleteMediaAfterCommit(detachedMediaIds);

        Recipe detail = repository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));


        return enrich(RecipeMapper.toDTO(detail), detail);
    }

    @Override
    @Transactional
    public RecipeResponse updateStatus(UUID id, RecipeStatus status) {
        if (!hasAnyRole(RECIPE_MANAGER_ROLES)) {
            throw new AppException(RecipeErrorCode.RECIPE_ACCESS_DENIED);
        }
        if (!STAFF_SETTABLE_STATUSES.contains(status)) {
            throw new AppException(RecipeErrorCode.INVALID_RECIPE_STATUS);
        }
        Recipe recipe = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        if (recipe.getRecipeStatus() == RecipeStatus.PERSONAL) {
            throw new AppException(RecipeErrorCode.RECIPE_ACCESS_DENIED);
        }
        if (recipe.getRecipeStatus() != status) {
            if (status == RecipeStatus.PUBLISHED) {
                recipe.setPublishedAt(LocalDateTime.now());
            }
            RecipeStatus statusBefore = recipe.getRecipeStatus();
            recipe.setRecipeStatus(status);
            repository.save(recipe);
            publishIfPublished(statusBefore, status);
        }
        return enrich(RecipeMapper.toDTO(recipe), recipe);
    }

    private static final Set<RecipeStatus> STAFF_SETTABLE_STATUSES =
            EnumSet.of(RecipeStatus.PUBLISHED, RecipeStatus.HIDDEN, RecipeStatus.DRAFT);

    @Override
    @Transactional
    public void hardDelete(UUID id) {
        Recipe recipe = repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        ensureCanDelete(recipe);
        RecipeStatus statusBefore = recipe.getRecipeStatus();
        deletionHelper.hardDelete(recipe);
        publishIfPublished(statusBefore);
    }

    // A published recipe appeared, changed or went away: recommendations are rebuilt after the commit.
    private void publishIfPublished(RecipeStatus... statuses) {
        for (RecipeStatus status : statuses) {
            if (status == RecipeStatus.PUBLISHED) {
                eventPublisher.publishEvent(new RecommendationDataChangedEvent());
                return;
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RecipeSummaryResponse> search(
            UUID userId,
            UUID categoryId,
            String search,
            DifficultyEnum difficulty,
            RecipeStatus recipeStatus,
            boolean excludeMyAllergens,
            boolean vegetarianOnly,
            Pageable pageable
    ) {
        boolean isManager = hasAnyRole(RECIPE_MANAGER_ROLES);
        Set<UUID> myAllergenIds = recipeAllergenService.currentCustomerAllergenIds();
        UUID personalOwnerId = !isManager && hasAnyRole(CUSTOMER_ROLES)
                ? SecurityUtils.getCurrentUserId()
                : null;
        Specification<Recipe> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (!isManager) {
                Predicate published = cb.equal(root.get("recipeStatus"), RecipeStatus.PUBLISHED);
                if (personalOwnerId != null) {
                    Predicate ownPersonal = cb.and(
                            cb.equal(root.get("recipeStatus"), RecipeStatus.PERSONAL),
                            cb.equal(root.get("user").get("userId"), personalOwnerId));
                    predicates.add(cb.or(published, ownPersonal));
                } else {
                    predicates.add(published);
                }
            }

            if (userId != null) {
                predicates.add(cb.equal(root.get("user").get("userId"), userId));
            }

            if (categoryId != null) {
                predicates.add(cb.equal(root.get("recipeCategory").get("id"), categoryId));
            }

            if (search != null && !search.isBlank()) {
                String keyword = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.like(cb.lower(root.get("title")), keyword));
            }

            if (difficulty != null) {
                predicates.add(cb.equal(root.get("difficulty"), difficulty));
            }

            if (recipeStatus != null) {
                predicates.add(cb.equal(root.get("recipeStatus"), recipeStatus));
            }

            // Leaves out recipes with an ingredient that contains one of the customer's allergens.
            if (excludeMyAllergens && !myAllergenIds.isEmpty() && query != null) {
                Subquery<Integer> withAllergen = query.subquery(Integer.class);
                Root<RecipeIngredient> recipeIngredient = withAllergen.from(RecipeIngredient.class);
                Root<IngredientAllergen> ingredientAllergen = withAllergen.from(IngredientAllergen.class);
                withAllergen.select(cb.literal(1)).where(
                        cb.equal(recipeIngredient.get("recipe"), root),
                        cb.equal(ingredientAllergen.get("ingredientId"), recipeIngredient.get("ingredient").get("id")),
                        ingredientAllergen.get("allergenId").in(myAllergenIds));
                predicates.add(cb.not(cb.exists(withAllergen)));
            }

            // Vegetarian: the recipe has ingredients and none of them is anything but VEGETARIAN
            // (an UNKNOWN ingredient also leaves the recipe out).
            if (vegetarianOnly && query != null) {
                Subquery<Integer> anyLine = query.subquery(Integer.class);
                Root<RecipeIngredient> line = anyLine.from(RecipeIngredient.class);
                anyLine.select(cb.literal(1)).where(cb.equal(line.get("recipe"), root));
                Subquery<Integer> notVegetarianLine = query.subquery(Integer.class);
                Root<RecipeIngredient> other = notVegetarianLine.from(RecipeIngredient.class);
                notVegetarianLine.select(cb.literal(1)).where(
                        cb.equal(other.get("recipe"), root),
                        cb.notEqual(other.get("ingredient").get("vegetarianStatus"), VegetarianStatus.VEGETARIAN));
                predicates.add(cb.exists(anyLine));
                predicates.add(cb.not(cb.exists(notVegetarianLine)));
            }

            if (query != null && !Long.class.equals(query.getResultType()) && !long.class.equals(query.getResultType())) {
                root.fetch("media", JoinType.LEFT);
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Recipe> page = repository.findAll(spec, pageable);

        List<Recipe> recipes = page.getContent();
        List<UUID> recipeIds = recipes.stream().map(Recipe::getId).toList();

        Map<UUID, UserSummaryResponse> summariesByUserId = userSummaryService.getSummaries(recipes.stream()
                .map(r -> r.getUser() != null ? r.getUser().getUserId() : null)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet()));

        Map<UUID, Set<UUID>> allergenIdsByRecipeId = myAllergenIds.isEmpty()
                ? Map.of()
                : recipeAllergenService.getAllergenIdsByRecipeIds(recipeIds);
        Map<UUID, VegetarianStatus> vegetarianByRecipeId = recipeDietService.getStatusByRecipeIds(recipeIds);

        Map<UUID, Long> stepCountByRecipeId = new HashMap<>();
        Map<UUID, List<RecipeImage>> imagesByRecipeId = new HashMap<>();
        if (!recipeIds.isEmpty()) {
            recipeStepRepository.countByRecipeIds(recipeIds)
                    .forEach(c -> stepCountByRecipeId.put(c.getRecipeId(), c.getTotal()));
            recipeImageRepository.findByRecipeIdsWithMedia(recipeIds)
                    .forEach(image -> imagesByRecipeId
                            .computeIfAbsent(image.getRecipe().getId(), k -> new ArrayList<>())
                            .add(image));
        }

        List<RecipeSummaryResponse> content = recipes.stream().map(r -> {
            RecipeSummaryResponse summary = RecipeMapper.toSummary(
                    r,
                    r.getUser() != null ? summariesByUserId.get(r.getUser().getUserId()) : null,
                    imagesByRecipeId.getOrDefault(r.getId(), List.of()),
                    stepCountByRecipeId.getOrDefault(r.getId(), 0L));
            summary.setContainsMyAllergens(!Collections.disjoint(
                    allergenIdsByRecipeId.getOrDefault(r.getId(), Set.of()), myAllergenIds));
            summary.setVegetarianStatus(vegetarianByRecipeId.get(r.getId()));
            return summary;
        }).toList();

        return PageResponse.<RecipeSummaryResponse>builder()
                .content(content)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    private List<RecipeTool> saveRecipeTools(Recipe recipe, List<ToolEmbeddedRequest> requests) {
        return recipeToolRepository.saveAll(requests.stream().map(r -> RecipeTool.builder()
                .recipe(recipe)
                .tool(catalogItemResolver.requirePublishedTool(r.getToolId()))
                .quantity(r.getQuantity())
                .note(r.getNote())
                .build()).toList());
    }

    private List<RecipeIngredient> saveRecipeIngredients(Recipe recipe, List<IngredientEmbeddedRequest> requests) {
        return recipeIngredientRepository.saveAll(requests.stream().map(r -> RecipeIngredient.builder()
                .recipe(recipe)
                .ingredient(catalogItemResolver.requirePublishedIngredient(r.getIngredientId()))
                .quantity(r.getQuantity())
                .unit(catalogItemResolver.publishedUnitOrNull(r.getUnitId()))
                .note(r.getNote())
                .build()).toList());
    }

    private static Map<UUID, RecipeTool> byToolId(List<RecipeTool> links) {
        Map<UUID, RecipeTool> map = new HashMap<>();
        for (RecipeTool link : nullToEmpty(links)) {
            map.put(link.getTool().getId(), link);
        }
        return map;
    }

    private static Map<UUID, RecipeIngredient> byIngredientId(List<RecipeIngredient> links) {
        Map<UUID, RecipeIngredient> map = new HashMap<>();
        for (RecipeIngredient link : nullToEmpty(links)) {
            map.put(link.getIngredient().getId(), link);
        }
        return map;
    }

    private void saveRecipeImages(Recipe recipe, List<UUID> mediaIds, Map<UUID, Media> mediaById,
                                  Set<UUID> currentlyAttachedMediaIds) {
        mediaHelper.validateUniqueMediaIds(mediaIds);
        List<RecipeImage> links = new ArrayList<>();
        for (int index = 0; index < mediaIds.size(); index++) {
            links.add(RecipeImage.builder()
                    .recipe(recipe)
                    .media(mediaHelper.resolveMedia(mediaIds.get(index), MediaType.IMAGE, mediaById, currentlyAttachedMediaIds))
                    .sortOrder(index + 1)
                    .build());
        }
        recipeImageRepository.saveAll(links);
    }

    private List<UUID> collectRequestedMediaIds(RecipeRequest request) {
        return collectRequestedMediaIds(request.getVideoId(), nullToEmpty(request.getImageIds()), nullToEmpty(request.getSteps()));
    }

    private List<UUID> collectRequestedMediaIds(UUID videoId, List<UUID> imageIds,
                                                List<RecipeStepEmbeddedRequest> steps) {
        List<UUID> ids = new ArrayList<>();
        if (videoId != null) ids.add(videoId);
        ids.addAll(imageIds);
        steps.stream().map(RecipeStepEmbeddedRequest::getImageIds)
                .filter(java.util.Objects::nonNull).forEach(ids::addAll);
        return ids;
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

}
