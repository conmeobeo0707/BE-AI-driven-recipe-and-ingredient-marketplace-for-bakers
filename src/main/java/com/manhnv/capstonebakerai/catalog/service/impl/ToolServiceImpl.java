package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.dto.request.ApproveCatalogItemRequest;
import com.manhnv.capstonebakerai.catalog.dto.request.ToolRequest;
import com.manhnv.capstonebakerai.common.response.PageResponse;
import com.manhnv.capstonebakerai.catalog.dto.response.ToolResponse;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.exception.RecipeCatalogErrorCode;
import com.manhnv.capstonebakerai.catalog.helper.CatalogStatusGuard;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.mapper.ToolMapper;
import com.manhnv.capstonebakerai.catalog.service.CatalogUsageCounter;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.service.ToolService;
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
public class ToolServiceImpl implements ToolService {

    private final ToolRepository repository;
    private final CatalogUsageCounter usageCounter;
    private final IngredientNormalizer normalizer;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ToolResponse> getAll(CatalogStatus requestedStatus, String search, Pageable pageable) {
        CatalogStatus status = CatalogStatusGuard.viewableStatus(requestedStatus);
        Pageable validatedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                pageable.getSort()
        );

        Page<Tool> page = (search != null && !search.isBlank())
                ? repository.findByStatusAndNameContainingIgnoreCase(status, search.trim(), validatedPageable)
                : repository.findByStatus(status, validatedPageable);

        Map<UUID, Long> counts = usageCounter.countToolUsage(
                page.getContent().stream().map(Tool::getId).toList());
        List<ToolResponse> list = page.getContent().stream()
                .map(tool -> withUsage(tool, counts.getOrDefault(tool.getId(), 0L)))
                .toList();

        return PageResponse.<ToolResponse>builder()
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
    public ToolResponse getById(UUID id) {
        Tool entity = find(id);
        CatalogStatusGuard.viewableStatus(entity.getStatus());
        return detailed(entity);
    }

    @Override
    @Transactional
    public ToolResponse create(ToolRequest request) {
        String name = validName(request.getName());
        String normalized = normalizer.canonical(name);
        Tool entity = repository.findAllByOrderByNameAscIdAsc().stream()
                .filter(existing -> normalized.equals(normalizer.canonical(existing.getName())))
                .findFirst()
                .map(existing -> {
                    if (existing.getStatus() == CatalogStatus.PUBLISHED) {
                        throw nameTaken(name);
                    }
                    return existing;
                })
                .orElseGet(() -> ToolMapper.toEntity(request));
        entity.setName(name);
        entity.setStatus(CatalogStatus.PUBLISHED);
        return detailed(save(entity));
    }

    @Override
    @Transactional
    public ToolResponse update(UUID id, ToolRequest request) {
        Tool existing = find(id);
        rename(existing, validName(request.getName()));
        return detailed(save(existing));
    }

    @Override
    @Transactional
    public ToolResponse approve(UUID id, ApproveCatalogItemRequest request) {
        Tool existing = find(id);
        if (existing.getStatus() == CatalogStatus.PUBLISHED) {
            throw new AppException(RecipeCatalogErrorCode.ALREADY_PUBLISHED);
        }
        if (request != null && request.getName() != null && !request.getName().isBlank()) {
            rename(existing, validName(request.getName()));
        }
        existing.setStatus(CatalogStatus.PUBLISHED);
        return detailed(save(existing));
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        Tool tool = find(id);
        if (!usageCounter.countToolUsage(List.of(id)).isEmpty()) {
            throw new AppException(RecipeCatalogErrorCode.TOOL_IN_USE);
        }
        repository.delete(tool);
    }

    private void rename(Tool tool, String name) {
        if (repository.existsByNormalizedNameAndIdNot(name, tool.getId())
                || nameUsedByAnotherTool(name, tool.getId())) {
            throw nameTaken(name);
        }
        tool.setName(name);
    }

    private boolean nameUsedByAnotherTool(String name, UUID id) {
        String normalized = normalizer.canonical(name);
        return repository.findAllByOrderByNameAscIdAsc().stream()
                .anyMatch(other -> !other.getId().equals(id) && normalized.equals(normalizer.canonical(other.getName())));
    }

    private Tool find(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new AppException(RecipeCatalogErrorCode.TOOL_NOT_FOUND));
    }

    private Tool save(Tool tool) {
        try {
            return repository.saveAndFlush(tool);
        } catch (DataIntegrityViolationException exception) {
            throw nameTaken(tool.getName());
        }
    }

    private ToolResponse detailed(Tool tool) {
        return withUsage(tool, usageCounter.countToolUsage(List.of(tool.getId()))
                .getOrDefault(tool.getId(), 0L));
    }

    private static ToolResponse withUsage(Tool tool, long usageCount) {
        ToolResponse response = ToolMapper.toDTO(tool);
        response.setUsageCount(usageCount);
        return response;
    }

    private String validName(String name) {
        if (name == null || name.isBlank()) {
            throw new AppException(RecipeCatalogErrorCode.NAME_REQUIRED);
        }
        return normalizer.tidy(name);
    }

    private static AppException nameTaken(String name) {
        return new AppException(RecipeCatalogErrorCode.TOOL_NAME_ALREADY_EXISTS, "Tool '" + name + "' already exists");
    }
}
