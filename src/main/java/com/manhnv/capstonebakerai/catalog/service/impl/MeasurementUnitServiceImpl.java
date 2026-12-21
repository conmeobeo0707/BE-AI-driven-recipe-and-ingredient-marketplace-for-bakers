package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.catalog.mapper.MeasurementUnitMapper;
import com.manhnv.capstonebakerai.catalog.service.CatalogUsageCounter;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.MeasurementUnitAliasService;
import com.manhnv.capstonebakerai.catalog.service.MeasurementUnitService;
import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.helper.CatalogStatusGuard;

import com.manhnv.capstonebakerai.catalog.dto.request.MeasurementUnitRequest;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitResponse;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.exception.MeasurementUnitErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeasurementUnitServiceImpl implements MeasurementUnitService {

    private final MeasurementUnitRepository repository;
    private final MeasurementUnitAliasService aliasService;
    private final CatalogUsageCounter usageCounter;
    private final IngredientNormalizer normalizer;

    @Override
    public PageResponse<MeasurementUnitResponse> getAll(CatalogStatus requestedStatus, String search, Pageable pageable) {
        CatalogStatus status = CatalogStatusGuard.viewableStatus(requestedStatus);
        Pageable validated = VietnameseOrder.sortNameInVietnamese(pageable);
        Page<MeasurementUnit> page = (search != null && !search.isBlank())
                ? repository.findByStatusAndNameContainingIgnoreCase(status, search.trim(), validated)
                : repository.findByStatus(status, validated);
        Map<UUID, Long> counts = usageCounter.countUnitUsage(
                page.getContent().stream().map(MeasurementUnit::getId).toList());
        return PageResponse.<MeasurementUnitResponse>builder()
                .content(page.getContent().stream()
                        .map(unit -> MeasurementUnitMapper.toDTO(unit, counts.getOrDefault(unit.getId(), 0L))).toList())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .currentPage(page.getNumber())
                .size(page.getSize())
                .hasNext(page.hasNext())
                .build();
    }

    @Override
    public MeasurementUnitResponse getById(UUID id) {
        MeasurementUnit unit = find(id);
        CatalogStatusGuard.viewableStatus(unit.getStatus());
        return detailed(unit);
    }

    @Override
    @Transactional
    public MeasurementUnitResponse create(MeasurementUnitRequest request) {
        aliasService.lockNameRegistry();
        String name = aliasService.validName(request.getName());
        String normalized = normalizer.canonical(name);
        MeasurementUnit unit = repository.findAllByOrderByNameAscIdAsc().stream()
                .filter(existing -> normalized.equals(normalizer.canonical(existing.getName())))
                .findFirst()
                .map(existing -> {
            if (existing.getStatus() == CatalogStatus.PUBLISHED) {
                throw nameTaken(name);
            }
            return existing;
        }).orElseGet(() -> MeasurementUnitMapper.toEntity(request));
        ensureNameAvailable(name, unit.getId());
        unit.setName(name);
        unit.setStatus(CatalogStatus.PUBLISHED);
        MeasurementUnit saved = save(unit);
        aliasService.addAll(saved, request.getAliases());
        return detailed(saved);
    }

    @Override
    @Transactional
    public MeasurementUnitResponse update(UUID id, MeasurementUnitRequest request) {
        aliasService.lockNameRegistry();
        MeasurementUnit unit = find(id);
        rename(unit, aliasService.validName(request.getName()));
        return detailed(save(unit));
    }

    @Override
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

    @Override
    @Transactional
    public void delete(UUID id) {
        MeasurementUnit unit = find(id);
        if (!usageCounter.countUnitUsage(List.of(id)).isEmpty()) {
            throw new AppException(MeasurementUnitErrorCode.UNIT_IN_USE);
        }
        repository.delete(unit);
    }

    private void rename(MeasurementUnit unit, String name) {
        if (repository.existsByNormalizedNameAndIdNot(name, unit.getId())) {
            throw nameTaken(name);
        }
        ensureNameAvailable(name, unit.getId());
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
        long usage = usageCounter.countUnitUsage(List.of(unit.getId())).getOrDefault(unit.getId(), 0L);
        MeasurementUnitResponse response = MeasurementUnitMapper.toDTO(unit, usage);
        response.setAliases(aliasService.getAliases(unit.getId()));
        return response;
    }

    /** Same check as the alias service's, but the error names the name as the user typed it. */
    private void ensureNameAvailable(String name, UUID id) {
        try {
            aliasService.ensureUnitNameAvailable(normalizer.canonical(name), id);
        } catch (AppException exception) {
            if (exception.getErrorCode() == MeasurementUnitErrorCode.NAME_ALREADY_IN_USE) throw nameTaken(name);
            throw exception;
        }
    }

    private static AppException nameTaken(String name) {
        return MeasurementUnitAliasServiceImpl.nameInUse(List.of(name));
    }
}
