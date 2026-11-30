package com.manhnv.capstonebakerai.recipe.unit.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.PageResponse;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.recipe.helper.CatalogStatusGuard;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.unit.dto.MeasurementUnitRequest;
import com.manhnv.capstonebakerai.recipe.unit.dto.MeasurementUnitResponse;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.recipe.unit.exception.MeasurementUnitErrorCode;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeasurementUnitService {

    private final MeasurementUnitRepository repository;
    private final MeasurementUnitAliasService aliasService;
    private final RecipeIngredientRepository recipeIngredientRepository;
    private final IngredientNormalizer normalizer;

    public PageResponse<MeasurementUnitResponse> getAll(CatalogStatus requestedStatus, String search, Pageable pageable) {
        CatalogStatus status = CatalogStatusGuard.viewableStatus(requestedStatus);
        Pageable validated = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
        Page<MeasurementUnit> page = (search != null && !search.isBlank())
                ? repository.findByStatusAndNameContainingIgnoreCase(status, search.trim(), validated)
                : repository.findByStatus(status, validated);
        Map<UUID, Long> counts = CatalogStatusGuard.toCountMap(recipeIngredientRepository.countByUnitIds(
                page.getContent().stream().map(MeasurementUnit::getId).toList()));
        return PageResponse.<MeasurementUnitResponse>builder()
                .content(page.getContent().stream().map(unit -> toResponse(unit, counts.getOrDefault(unit.getId(), 0L))).toList())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    public MeasurementUnitResponse getById(UUID id) {
        MeasurementUnit unit = find(id);
        CatalogStatusGuard.viewableStatus(unit.getStatus());
        return detailed(unit);
    }

    @Transactional
    public MeasurementUnitResponse create(MeasurementUnitRequest request) {
        aliasService.lockNameRegistry();
        String name = aliasService.validName(request.getName());
        String normalized = normalizer.normalize(name);
        MeasurementUnit unit = repository.findAllByOrderByNameAscIdAsc().stream()
                .filter(existing -> normalized.equals(normalizer.normalize(existing.getName())))
                .findFirst()
                .map(existing -> {
            if (existing.getStatus() == CatalogStatus.PUBLISHED) {
                throw nameTaken(name);
            }
            return existing;
        }).orElseGet(MeasurementUnit::new);
        aliasService.ensureUnitNameAvailable(normalized, unit.getId());
        unit.setName(name);
        unit.setStatus(CatalogStatus.PUBLISHED);
        MeasurementUnit saved = save(unit);
        aliasService.addAll(saved, request.getAliases());
        return detailed(saved);
    }

    @Transactional
    public MeasurementUnitResponse update(UUID id, MeasurementUnitRequest request) {
        aliasService.lockNameRegistry();
        MeasurementUnit unit = find(id);
        rename(unit, aliasService.validName(request.getName()));
        return detailed(save(unit));
    }

    @Transactional
    public MeasurementUnitResponse approve(UUID id, ApproveCatalogItemRequest request) {
        aliasService.lockNameRegistry();
        MeasurementUnit unit = find(id);
        if (unit.getStatus() == CatalogStatus.PUBLISHED) {
            throw new AppException(RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        }
        if (request != null && request.getName() != null && !request.getName().isBlank()) {
            rename(unit, aliasService.validName(request.getName()));
        }
        unit.setStatus(CatalogStatus.PUBLISHED);
        return detailed(save(unit));
    }

    @Transactional
    public void delete(UUID id) {
        MeasurementUnit unit = find(id);
        if (!recipeIngredientRepository.countByUnitIds(List.of(id)).isEmpty()) {
            throw new AppException(MeasurementUnitErrorCode.UNIT_IN_USE);
        }
        repository.delete(unit);
    }

    private void rename(MeasurementUnit unit, String name) {
        if (repository.existsByNormalizedNameAndIdNot(name, unit.getId())) {
            throw nameTaken(name);
        }
        aliasService.ensureUnitNameAvailable(normalizer.normalize(name), unit.getId());
        unit.setName(name);
    }

    private MeasurementUnit find(UUID id) {
        return repository.findById(id).orElseThrow(() -> new AppException(MeasurementUnitErrorCode.UNIT_NOT_FOUND));
    }

    private MeasurementUnit save(MeasurementUnit unit) {
        try {
            return repository.saveAndFlush(unit);
        } catch (DataIntegrityViolationException exception) {
            throw nameTaken(unit.getName());
        }
    }

    private MeasurementUnitResponse detailed(MeasurementUnit unit) {
        long usage = recipeIngredientRepository.countByUnitIds(List.of(unit.getId())).stream()
                .mapToLong(row -> ((Number) row[1]).longValue()).sum();
        MeasurementUnitResponse response = toResponse(unit, usage);
        response.setAliases(aliasService.getAliases(unit.getId()));
        return response;
    }

    private static MeasurementUnitResponse toResponse(MeasurementUnit unit, long usageCount) {
        return MeasurementUnitResponse.builder()
                .id(unit.getId())
                .name(unit.getName())
                .status(unit.getStatus())
                .usageCount(usageCount)
                .build();
    }

    private static AppException nameTaken(String name) {
        return new AppException(MeasurementUnitErrorCode.NAME_ALREADY_IN_USE, "Unit '" + name + "' already exists");
    }
}
