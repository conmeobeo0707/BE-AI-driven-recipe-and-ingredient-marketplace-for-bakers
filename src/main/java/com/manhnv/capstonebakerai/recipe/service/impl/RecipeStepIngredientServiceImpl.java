package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.recipe.dto.request.RecipeStepIngredientRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeStepIngredientResponse;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import com.manhnv.capstonebakerai.recipe.mapper.RecipeStepIngredientMapper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeStepIngredientService;
import lombok.RequiredArgsConstructor;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeStepErrors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecipeStepIngredientServiceImpl implements RecipeStepIngredientService {

    private final RecipeStepIngredientRepository repository;
    private final RecipeStepRepository recipeStepRepository;
    private final RecipeStepResourceHelper stepResourceHelper;

    @Override
    @Transactional(readOnly = true)
    public List<RecipeStepIngredientResponse> getAll() {
        List<RecipeStepIngredient> links = isStaff()
                ? repository.findAll()
                : repository.findByRecipeStep_Recipe_RecipeStatus(RecipeStatus.PUBLISHED);
        return links.stream().map(RecipeStepIngredientMapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeStepIngredientResponse getById(UUID id) {
        RecipeStepIngredient entity = find(id);
        requireReadable(entity.getRecipeStep().getRecipe());
        return RecipeStepIngredientMapper.toDTO(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipeStepIngredientResponse> getByRecipeStep(UUID recipeStepId) {
        if (!isStaff()) {
            requireReadable(recipeStepRepository.findById(recipeStepId).map(RecipeStep::getRecipe).orElse(null));
        }
        return repository.findByRecipeStep_Id(recipeStepId).stream().map(RecipeStepIngredientMapper::toDTO).toList();
    }

    // Roles are enforced by SecurityConfig / @PreAuthorize; the recipe status needs the recipe from the database.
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

    @Override
    @Transactional
    public RecipeStepIngredientResponse create(RecipeStepIngredientRequest request) {
        RecipeStepIngredient entity = RecipeStepIngredientMapper.toEntity(request);
        apply(entity, request);
        return RecipeStepIngredientMapper.toDTO(repository.save(entity));
    }

    @Override
    @Transactional
    public RecipeStepIngredientResponse update(UUID id, RecipeStepIngredientRequest request) {
        RecipeStepIngredient entity = find(id);
        requireNotPersonal(entity.getRecipeStep().getRecipe());
        apply(entity, request);
        return RecipeStepIngredientMapper.toDTO(repository.save(entity));
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        RecipeStepIngredient entity = find(id);
        requireNotPersonal(entity.getRecipeStep().getRecipe());
        repository.delete(entity);
    }

    private RecipeStepIngredient find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_STEP_INGREDIENT_NOT_FOUND));
    }

    private void apply(RecipeStepIngredient entity, RecipeStepIngredientRequest request) {
        RecipeStep step = recipeStepRepository.findById(request.getRecipeStepId())
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_STEP_NOT_FOUND));
        requireNotPersonal(step.getRecipe());
        RecipeIngredient recipeIngredient = stepResourceHelper.findRecipeIngredient(step, request.getRecipeIngredientId());
        validateQuantity(entity.getId(), step, recipeIngredient, request.getQuantity());
        entity.setRecipeStep(step);
        entity.setRecipeIngredient(recipeIngredient);
        entity.setQuantity(request.getQuantity());
        entity.setNote(RecipeStepIngredientMapper.trimToNull(request.getNote()));
    }

    private void validateQuantity(UUID entityId, RecipeStep step, RecipeIngredient recipeIngredient, BigDecimal quantity) {
        List<RecipeStepIngredient> others = repository.findByRecipeIngredient_Id(recipeIngredient.getId()).stream()
                .filter(link -> entityId == null || !entityId.equals(link.getId()))
                .toList();
        if (others.stream().anyMatch(link -> step.getId().equals(link.getRecipeStep().getId()))) {
            throw RecipeStepErrors.ingredientDuplicateInStep(recipeIngredient.getId(), step.getStepNumber());
        }
        BigDecimal recipeQty = recipeIngredient.getQuantity() == null ? BigDecimal.ZERO : recipeIngredient.getQuantity();
        BigDecimal total = others.stream()
                .map(link -> link.getQuantity() == null ? BigDecimal.ZERO : link.getQuantity())
                .reduce(quantity, BigDecimal::add);
        if (total.compareTo(recipeQty) > 0) {
            throw RecipeStepErrors.ingredientTotalExceeds("recipeIngredientId", recipeIngredient.getId(), step.getStepNumber(), total, recipeQty);
        }
    }
}
