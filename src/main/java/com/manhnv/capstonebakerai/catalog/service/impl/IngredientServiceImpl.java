package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.IngredientAllergenService;
import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.IngredientRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientResponse;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.helper.CatalogStatusGuard;
import com.manhnv.capstonebakerai.catalog.service.IngredientAliasService;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.mapper.IngredientMapper;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.service.CatalogUsageCounter;
import com.manhnv.capstonebakerai.catalog.service.IngredientService;
import com.manhnv.capstonebakerai.catalog.exception.IngredientAliasErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class IngredientServiceImpl implements IngredientService {

    private final IngredientRepository repository;
    private final CatalogUsageCounter usageCounter;
    private final IngredientAliasService aliasService;
    private final IngredientNormalizer normalizer;
    private final IngredientAllergenService ingredientAllergenService;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<IngredientResponse> getAll(CatalogStatus requestedStatus, String search, UUID allergenId,
                                                   boolean missingAllergenInfo, VegetarianStatus vegetarianStatus,
                                                   Pageable pageable) {
        CatalogStatus status = CatalogStatusGuard.viewableStatus(requestedStatus);
        Pageable validatedPageable = VietnameseOrder.sortNameInVietnamese(pageable);

        boolean hasSearch = search != null && !search.isBlank();
        Page<Ingredient> page;
        if (missingAllergenInfo) {
            page = repository.findByStatusWithoutAllergens(status, namePattern(search), validatedPageable);
        } else if (allergenId != null) {
            page = repository.findByStatusAndAllergen(status, namePattern(search), allergenId, validatedPageable);
        } else if (vegetarianStatus != null) {
            page = repository.findByStatusAndVegetarianStatus(status, namePattern(search), vegetarianStatus, validatedPageable);
        } else if (hasSearch) {
            page = repository.findByStatusAndNameContainingIgnoreCase(status, search.trim(), validatedPageable);
        } else {
            page = repository.findByStatus(status, validatedPageable);
        }

        List<UUID> ids = page.getContent().stream().map(Ingredient::getId).toList();
        Map<UUID, Long> counts = usageCounter.countIngredientUsage(ids);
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
        String normalized = normalizer.canonical(name);
        Ingredient entity = repository.findAllByOrderByNameAscIdAsc().stream()
                .filter(existing -> normalized.equals(normalizer.canonical(existing.getName())))
                .findFirst()
                .map(existing -> {
                    if (existing.getStatus() == CatalogStatus.PUBLISHED) {
                        throw nameTaken(name);
                    }
                    return existing;
                })
                .orElseGet(() -> IngredientMapper.toEntity(request));
        // An AI-generated ingredient reused here may already be in published recipes.
        boolean reused = entity.getId() != null;
        ensureNameAvailable(name, entity.getId());
        entity.setName(name);
        entity.setStatus(CatalogStatus.PUBLISHED);
        if (request.getVegetarianStatus() != null) {
            entity.setVegetarianStatus(request.getVegetarianStatus());
        } else if (entity.getVegetarianStatus() == null) {
            entity.setVegetarianStatus(VegetarianStatus.UNKNOWN);
        }
        Ingredient saved = save(entity);
        aliasService.addAll(saved, request.getAliases());
        if (request.getAllergenIds() != null) {
            ingredientAllergenService.replace(saved.getId(), request.getAllergenIds());
        }
        if (reused) {
            eventPublisher.publishEvent(new RecommendationDataChangedEvent(saved.getId()));
        }
        return detailed(saved);
    }

    @Override
    @Transactional
    public IngredientResponse update(UUID id, IngredientRequest request) {
        aliasService.lockNameRegistry();
        Ingredient existing = find(id);
        String nameBefore = existing.getName();
        VegetarianStatus vegetarianBefore = existing.getVegetarianStatus();
        rename(existing, aliasService.validName(request.getName()));
        if (request.getVegetarianStatus() != null) {
            existing.setVegetarianStatus(request.getVegetarianStatus());
        }
        Ingredient saved = save(existing);
        boolean allergensChanged = false;
        if (request.getAllergenIds() != null) {
            Set<UUID> allergensBefore = ingredientAllergenService.getByIngredientId(saved.getId()).stream()
                    .map(AllergenResponse::id).collect(Collectors.toSet());
            allergensChanged = !allergensBefore.equals(request.getAllergenIds());
            ingredientAllergenService.replace(saved.getId(), request.getAllergenIds());
        }
        boolean recommendedDataChanged = allergensChanged || !Objects.equals(nameBefore, saved.getName())
                || vegetarianBefore != saved.getVegetarianStatus();
        // Recommendations read only the name, vegetarian status and allergens of an ingredient; whether a published
        // recipe uses it is checked against the cached catalog when the event arrives.
        if (recommendedDataChanged) {
            eventPublisher.publishEvent(new RecommendationDataChangedEvent(saved.getId()));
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
        boolean renamed = request != null && request.getName() != null && !request.getName().isBlank();
        if (renamed) {
            rename(existing, aliasService.validName(request.getName()));
        }
        existing.setStatus(CatalogStatus.PUBLISHED);
        IngredientResponse response = detailed(save(existing));
        if (renamed) {
            eventPublisher.publishEvent(new RecommendationDataChangedEvent(existing.getId()));
        }
        return response;
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        Ingredient ingredient = find(id);
        if (!usageCounter.countIngredientUsage(List.of(id)).isEmpty()) {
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
        ensureNameAvailable(name, ingredient.getId());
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

    /** Same check as the alias service's, but the error names the name as the user typed it. */
    private void ensureNameAvailable(String name, UUID id) {
        try {
            aliasService.ensureIngredientNameAvailable(normalizer.canonical(name), id);
        } catch (AppException exception) {
            if (exception.getErrorCode() == IngredientAliasErrorCode.NAME_ALREADY_IN_USE) throw nameTaken(name);
            throw exception;
        }
    }

    private static AppException nameTaken(String name) {
        return IngredientAliasServiceImpl.nameInUse(List.of(name));
    }

    private IngredientResponse detailed(Ingredient ingredient) {
        IngredientResponse response = IngredientMapper.toDTO(ingredient);
        response.setUsageCount(usageCounter.countIngredientUsage(List.of(ingredient.getId()))
                .getOrDefault(ingredient.getId(), 0L));
        response.setAliases(aliasService.getAliases(ingredient.getId()));
        response.setAllergens(ingredientAllergenService.getByIngredientId(ingredient.getId()));
        return response;
    }
}
