package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeToolRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeToolResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeToolMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.recipe.service.RecipeToolService;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import lombok.RequiredArgsConstructor;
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
public class RecipeToolServiceImpl implements RecipeToolService {

    private final RecipeToolRepository repository;
    private final RecipeRepository recipeRepository;
    private final CatalogItemResolver catalogItemResolver;
    private final RecipeStepResourceHelper stepResourceHelper;

    @Override
    @Transactional(readOnly = true)
    public List<RecipeToolResponse> getAll() {
        List<RecipeTool> links = isStaff()
                ? repository.findAll()
                : repository.findByRecipe_RecipeStatus(RecipeStatus.PUBLISHED);
        return links.stream().map(RecipeToolMapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeToolResponse getById(UUID id) {
        RecipeTool entity = find(id);
        requireReadable(entity.getRecipe());
        return RecipeToolMapper.toDTO(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipeToolResponse> getByRecipe(UUID recipeId) {
        if (!isStaff()) {
            requireReadable(recipeRepository.findById(recipeId).orElse(null));
        }
        return repository.findByRecipe_Id(recipeId).stream().map(RecipeToolMapper::toDTO).toList();
    }

    @Override
    @Transactional
    public RecipeToolResponse create(RecipeToolRequest request) {
        findEditableRecipe(request.getRecipeId());
        if (repository.existsByRecipe_IdAndTool_Id(request.getRecipeId(), request.getToolId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tool already exists in recipe");
        }
        RecipeTool entity = RecipeToolMapper.toEntity(request);
        apply(entity, request);
        return RecipeToolMapper.toDTO(repository.save(entity));
    }

    @Override
    @Transactional
    public RecipeToolResponse update(UUID id, RecipeToolRequest request) {
        RecipeTool entity = find(id);
        requireNotPersonal(entity.getRecipe());
        boolean recipeChanged = !entity.getRecipe().getId().equals(request.getRecipeId());
        UUID oldToolId = entity.getTool() == null ? null : entity.getTool().getId();
        if (recipeChanged) {
            stepResourceHelper.requireRecipeToolUnusedBySteps(entity.getId());
        }
        if ((recipeChanged || !request.getToolId().equals(oldToolId))
                && repository.existsByRecipe_IdAndTool_Id(request.getRecipeId(), request.getToolId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tool already exists in recipe");
        }
        stepResourceHelper.requireRecipeToolQuantityCoversSteps(entity.getId(), request.getQuantity());
        apply(entity, request);
        return RecipeToolMapper.toDTO(repository.save(entity));
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        RecipeTool entity = find(id);
        requireNotPersonal(entity.getRecipe());
        stepResourceHelper.requireRecipeToolUnusedBySteps(entity.getId());
        repository.delete(entity);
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

    private RecipeTool find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("RecipeTool not found"));
    }

    private void apply(RecipeTool entity, RecipeToolRequest request) {
        entity.setRecipe(findEditableRecipe(request.getRecipeId()));
        entity.setTool(catalogItemResolver.requirePublishedTool(request.getToolId()));
        entity.setQuantity(request.getQuantity());
        entity.setNote(request.getNote());
    }
}
