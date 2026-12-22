package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeIngredientRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeIngredientResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeIngredientMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.recipe.service.RecipeIngredientService;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Roles are enforced by SecurityConfig / @PreAuthorize on the controller.
 * Recipe status is checked here, because it needs the recipe from the database:
 * staff read every recipe, customers and guests only PUBLISHED ones; nobody edits a PERSONAL recipe.
 */
@Service
@RequiredArgsConstructor
public class RecipeIngredientServiceImpl implements RecipeIngredientService {

    private final RecipeIngredientRepository repository;
    private final RecipeRepository recipeRepository;
    private final CatalogItemResolver catalogItemResolver;
    private final RecipeStepResourceHelper stepResourceHelper;
    // Set by Spring after construction, so the constructor (and the code that calls it) stays as it was.
    private ApplicationEventPublisher eventPublisher = event -> { };

    @Autowired
    void setEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipeIngredientResponse> getAll() {
        List<RecipeIngredient> links = isStaff()
                ? repository.findAll()
                : repository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED);
        return links.stream().map(RecipeIngredientMapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeIngredientResponse getById(UUID id) {
        RecipeIngredient entity = find(id);
        requireReadable(entity.getRecipe());
        return RecipeIngredientMapper.toDTO(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipeIngredientResponse> getByRecipe(UUID recipeId) {
        if (!isStaff()) {
            requireReadable(recipeRepository.findById(recipeId).orElse(null));
        }
        return repository.findByRecipe_Id(recipeId).stream().map(RecipeIngredientMapper::toDTO).toList();
    }

    @Override
    @Transactional
    public RecipeIngredientResponse create(RecipeIngredientRequest request) {
        findEditableRecipe(request.getRecipeId());
        if (repository.existsByRecipe_IdAndIngredient_Id(request.getRecipeId(), request.getIngredientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingredient already exists in recipe");
        }
        RecipeIngredient entity = RecipeIngredientMapper.toEntity(request);
        apply(entity, request);
        RecipeIngredient saved = repository.save(entity);
        publishIfPublished(saved.getRecipe());
        return RecipeIngredientMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public RecipeIngredientResponse update(UUID id, RecipeIngredientRequest request) {
        RecipeIngredient entity = find(id);
        requireNotPersonal(entity.getRecipe());
        Recipe recipeBefore = entity.getRecipe();
        boolean recipeChanged = !entity.getRecipe().getId().equals(request.getRecipeId());
        UUID oldIngredientId = entity.getIngredient() == null ? null : entity.getIngredient().getId();
        if (recipeChanged) {
            stepResourceHelper.requireRecipeIngredientUnusedBySteps(entity.getId());
        }
        if ((recipeChanged || !request.getIngredientId().equals(oldIngredientId))
                && repository.existsByRecipe_IdAndIngredient_Id(request.getRecipeId(), request.getIngredientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingredient already exists in recipe");
        }
        stepResourceHelper.requireRecipeIngredientQuantityCoversSteps(entity.getId(), request.getQuantity());
        apply(entity, request);
        RecipeIngredient saved = repository.save(entity);
        publishIfPublished(recipeBefore, saved.getRecipe());
        return RecipeIngredientMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        RecipeIngredient entity = find(id);
        requireNotPersonal(entity.getRecipe());
        stepResourceHelper.requireRecipeIngredientUnusedBySteps(entity.getId());
        repository.delete(entity);
        publishIfPublished(entity.getRecipe());
    }

    // The ingredients of a published recipe decide its vegetarian status and allergens in recommendations.
    private void publishIfPublished(Recipe... recipes) {
        for (Recipe recipe : recipes) {
            if (recipe != null && recipe.getRecipeStatus() == RecipeStatus.PUBLISHED) {
                eventPublisher.publishEvent(new RecommendationDataChangedEvent());
                return;
            }
        }
    }

    private static boolean isStaff() {
        return SecurityUtils.hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF");
    }

    private static void requireReadable(Recipe recipe) {
        if (!isStaff() && (recipe == null || recipe.getRecipeStatus() != RecipeStatus.PUBLISHED)) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_PUBLISHED);
        }
    }

    private static void requireNotPersonal(Recipe recipe) {
        if (recipe.getRecipeStatus() == RecipeStatus.PERSONAL) {
            throw new AppException(RecipeErrorCode.RECIPE_ACCESS_DENIED);
        }
    }

    private Recipe findEditableRecipe(UUID recipeId) {
        Recipe recipe = recipeRepository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        requireNotPersonal(recipe);
        return recipe;
    }

    private RecipeIngredient find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("RecipeIngredient not found"));
    }

    private void apply(RecipeIngredient entity, RecipeIngredientRequest request) {
        entity.setRecipe(findEditableRecipe(request.getRecipeId()));
        entity.setIngredient(catalogItemResolver.requirePublishedIngredient(request.getIngredientId()));
        entity.setQuantity(request.getQuantity());
        entity.setUnit(catalogItemResolver.publishedUnitOrNull(request.getUnitId()));
        entity.setNote(request.getNote());
    }
}
