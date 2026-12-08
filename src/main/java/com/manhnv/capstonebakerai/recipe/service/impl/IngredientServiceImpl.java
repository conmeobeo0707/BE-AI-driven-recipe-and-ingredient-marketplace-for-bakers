package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.IngredientAllergenService;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.recipe.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.recipe.dto.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.recipe.helper.CatalogStatusGuard;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientAliasService;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.mapper.IngredientMapper;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.service.IngredientService;
import com.manhnv.capstonebakerai.recipe.ingredientalias.exception.IngredientAliasErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IngredientServiceImpl implements IngredientService {

    private final IngredientRepository repository;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final IngredientAliasService aliasService;
    private final IngredientNormalizer normalizer;
    private final IngredientAllergenService ingredientAllergenService;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<IngredientResponse> getAll(CatalogStatus requestedStatus, String search, UUID allergenId,
                                                   boolean missingAllergenInfo, Pageable pageable) {
        CatalogStatus status = CatalogStatusGuard.viewableStatus(requestedStatus);
        Pageable validatedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                pageable.getSort()
        );

        boolean hasSearch = search != null && !search.isBlank();
        Page<Ingredient> page;
        if (missingAllergenInfo) {
            page = repository.findByStatusWithoutAllergens(status, namePattern(search), validatedPageable);
        } else if (allergenId != null) {
            page = repository.findByStatusAndAllergen(status, namePattern(search), allergenId, validatedPageable);
        } else if (hasSearch) {
            page = repository.findByStatusAndNameContainingIgnoreCase(status, search.trim(), validatedPageable);
        } else {
            page = repository.findByStatus(status, validatedPageable);
        }

        List<UUID> ids = page.getContent().stream().map(Ingredient::getId).toList();
        Map<UUID, Long> counts = CatalogStatusGuard.toCountMap(recipeIngredientRepository.countByIngredientIds(ids));
        Map<UUID, List<AllergenResponse>> allergens = ingredientAllergenService.getByIngredientIds(ids);
        List<IngredientResponse> list = page.getContent().stream().map(ingredient -> {
            IngredientResponse response = IngredientMapper.toDTO(ingredient);
            response.setUsageCount(counts.getOrDefault(ingredient.getId(), 0L));
            response.setAllergens(allergens.getOrDefault(ingredient.getId(), List.of()));
            return response;
        }).toList();

        return PageResponse.<IngredientResponse>builder()
                .content(list)
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public IngredientResponse getById(UUID id) {
        Ingredient entity = find(id);
        CatalogStatusGuard.viewableStatus(entity.getStatus());
        return detailed(entity);
    }

    @Override
    @Transactional
    public IngredientResponse create(IngredientRequest request) {
        aliasService.lockNameRegistry();
        String name = aliasService.validName(request.getName());
        String normalized = normalizer.normalize(name);
        Ingredient entity = repository.findAllByOrderByNameAscIdAsc().stream()
                .filter(existing -> normalized.equals(normalizer.normalize(existing.getName())))
                .findFirst()
                .map(existing -> {
                    if (existing.getStatus() == CatalogStatus.PUBLISHED) {
                        throw nameTaken(name);
                    }
                    return existing;
                })
                .orElseGet(() -> IngredientMapper.toEntity(request));
        aliasService.ensureIngredientNameAvailable(normalized, entity.getId());
        entity.setName(name);
        entity.setStatus(CatalogStatus.PUBLISHED);
        Ingredient saved = save(entity);
        aliasService.addAll(saved, request.getAliases());
        if (request.getAllergenIds() != null) {
            ingredientAllergenService.replace(saved.getId(), request.getAllergenIds());
        }
        return detailed(saved);
    }

    @Override
    @Transactional
    public IngredientResponse update(UUID id, IngredientRequest request) {
        aliasService.lockNameRegistry();
        Ingredient existing = find(id);
        rename(existing, aliasService.validName(request.getName()));
        Ingredient saved = save(existing);
        if (request.getAllergenIds() != null) {
            ingredientAllergenService.replace(saved.getId(), request.getAllergenIds());
        }
        return detailed(saved);
    }

    @Override
    @Transactional
    public IngredientResponse approve(UUID id, ApproveCatalogItemRequest request) {
        aliasService.lockNameRegistry();
        Ingredient existing = find(id);
        if (existing.getStatus() == CatalogStatus.PUBLISHED) {
            throw new AppException(RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        }
        if (request != null && request.getName() != null && !request.getName().isBlank()) {
            rename(existing, aliasService.validName(request.getName()));
        }
        existing.setStatus(CatalogStatus.PUBLISHED);
        return detailed(save(existing));
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        Ingredient ingredient = find(id);
        if (!recipeIngredientRepository.countByIngredientIds(List.of(id)).isEmpty()) {
            throw new AppException(IngredientAliasErrorCode.INGREDIENT_IN_USE);
        }
        ingredientAllergenService.removeAll(id);
        repository.delete(ingredient);
    }

    private static String namePattern(String search) {
        if (search == null || search.isBlank()) {
            return "%";
        }
        String escaped = search.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private void rename(Ingredient ingredient, String name) {
        if (repository.existsByNormalizedNameAndIdNot(name, ingredient.getId())) {
            throw nameTaken(name);
        }
        aliasService.ensureIngredientNameAvailable(normalizer.normalize(name), ingredient.getId());
        ingredient.setName(name);
    }

    private Ingredient find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new AppException(IngredientAliasErrorCode.INGREDIENT_NOT_FOUND));
    }

    private Ingredient save(Ingredient ingredient) {
        try {
            return repository.saveAndFlush(ingredient);
        } catch (DataIntegrityViolationException exception) {
            throw nameTaken(ingredient.getName());
        }
    }

    private static AppException nameTaken(String name) {
        return new AppException(IngredientAliasErrorCode.NAME_ALREADY_IN_USE, "Ingredient '" + name + "' already exists");
    }

    private IngredientResponse detailed(Ingredient ingredient) {
        IngredientResponse response = IngredientMapper.toDTO(ingredient);
        response.setUsageCount(CatalogStatusGuard.toCountMap(
                recipeIngredientRepository.countByIngredientIds(List.of(ingredient.getId())))
                .getOrDefault(ingredient.getId(), 0L));
        response.setAliases(aliasService.getAliases(ingredient.getId()));
        response.setAllergens(ingredientAllergenService.getByIngredientId(ingredient.getId()));
        return response;
    }
}
