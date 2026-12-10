package com.manhnv.capstonebakerai.catalog.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.dto.response.MeasurementUnitAliasResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.SaveMeasurementUnitAliasRequest;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnitAlias;
import com.manhnv.capstonebakerai.catalog.exception.MeasurementUnitErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeasurementUnitAliasService {

    private final MeasurementUnitAliasRepository aliasRepository;
    private final MeasurementUnitRepository unitRepository;
    private final IngredientNormalizer normalizer;

    public List<MeasurementUnitAliasResponse> getAliases(UUID unitId) {
        findUnit(unitId);
        return aliasRepository.findAllByUnit_IdOrderByAliasAsc(unitId).stream()
                .map(MeasurementUnitAliasService::toResponse).toList();
    }

    @Transactional
    public MeasurementUnitAliasResponse add(UUID unitId, SaveMeasurementUnitAliasRequest request) {
        aliasRepository.lockNameRegistry();
        MeasurementUnit unit = findUnit(unitId);
        String name = validName(request.alias());
        String normalized = normalizer.canonical(name);
        ensureAliasAvailable(normalized, unitId, null);
        return toResponse(save(newAlias(unit, name, normalized)));
    }

    @Transactional
    public MeasurementUnitAliasResponse update(UUID unitId, UUID aliasId, SaveMeasurementUnitAliasRequest request) {
        aliasRepository.lockNameRegistry();
        findUnit(unitId);
        MeasurementUnitAlias alias = aliasRepository.findByIdAndUnit_Id(aliasId, unitId)
                .orElseThrow(() -> new AppException(MeasurementUnitErrorCode.ALIAS_NOT_FOUND));
        String name = validName(request.alias());
        String normalized = normalizer.canonical(name);
        ensureAliasAvailable(normalized, unitId, aliasId);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        return toResponse(save(alias));
    }

    @Transactional
    public void delete(UUID unitId, UUID aliasId) {
        aliasRepository.lockNameRegistry();
        MeasurementUnitAlias alias = aliasRepository.findByIdAndUnit_Id(aliasId, unitId)
                .orElseThrow(() -> new AppException(MeasurementUnitErrorCode.ALIAS_NOT_FOUND));
        aliasRepository.delete(alias);
        aliasRepository.flush();
    }

    @Transactional
    public void addAll(MeasurementUnit unit, List<SaveMeasurementUnitAliasRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return;
        }
        aliasRepository.lockNameRegistry();
        Map<String, String> byName = new LinkedHashMap<>();
        Set<String> repeated = new LinkedHashSet<>();
        for (SaveMeasurementUnitAliasRequest request : requests) {
            String name = validName(request.alias());
            if (byName.putIfAbsent(normalizer.canonical(name), name) != null) {
                repeated.add(name);
            }
        }
        if (!repeated.isEmpty()) {
            throw new AppException(MeasurementUnitErrorCode.DUPLICATE_NAMES_IN_REQUEST,
                    "The same name appears more than once in the request: " + String.join(", ", repeated));
        }

        byName.remove(normalizer.canonical(unit.getName()));
        Set<String> conflicts = new LinkedHashSet<>();
        for (MeasurementUnitAlias existing : aliasRepository.findAllByNormalizedAliasIn(byName.keySet())) {
            if (existing.getUnit().getId().equals(unit.getId())) {
                byName.remove(existing.getNormalizedAlias());
            } else {
                conflicts.add(byName.get(existing.getNormalizedAlias()));
            }
        }
        for (MeasurementUnit other : unitRepository.findAllByOrderByNameAscIdAsc()) {
            String name = byName.get(normalizer.canonical(other.getName()));
            if (name != null && !other.getId().equals(unit.getId())) {
                conflicts.add(name);
            }
        }
        if (!conflicts.isEmpty()) {
            throw new AppException(MeasurementUnitErrorCode.NAME_ALREADY_IN_USE,
                    "These names already belong to another unit: " + String.join(", ", conflicts));
        }

        byName.forEach((normalized, name) -> save(newAlias(unit, name, normalized)));
    }

    public void ensureUnitNameAvailable(String normalized, UUID unitId) {
        aliasRepository.findByNormalizedAlias(normalized).ifPresent(alias -> {
            if (!alias.getUnit().getId().equals(unitId)) {
                throw new AppException(MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
            }
        });
        if (ownerOfUnitName(normalized).filter(owner -> !owner.equals(unitId)).isPresent()) {
            throw new AppException(MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        }
    }

    public String validName(String name) {
        if (name == null || name.isBlank() || normalizer.tidy(name).length() > 50 || normalizer.canonical(name).isBlank()) {
            throw new AppException(MeasurementUnitErrorCode.INVALID_UNIT_NAME);
        }
        return normalizer.tidy(name);
    }

    public void lockNameRegistry() {
        aliasRepository.lockNameRegistry();
    }

    private void ensureAliasAvailable(String normalized, UUID unitId, UUID aliasId) {
        aliasRepository.findByNormalizedAlias(normalized).ifPresent(alias -> {
            if (alias.getId().equals(aliasId)) {
                return;
            }
            throw new AppException(alias.getUnit().getId().equals(unitId)
                    ? MeasurementUnitErrorCode.ALIAS_ALREADY_EXISTS
                    : MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        });
        if (ownerOfUnitName(normalized).filter(owner -> !owner.equals(unitId)).isPresent()) {
            throw new AppException(MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        }
    }

    private Optional<UUID> ownerOfUnitName(String normalized) {
        return unitRepository.findAllByOrderByNameAscIdAsc().stream()
                .filter(unit -> normalized.equals(normalizer.canonical(unit.getName())))
                .map(MeasurementUnit::getId)
                .findFirst();
    }

    private MeasurementUnit findUnit(UUID unitId) {
        return unitRepository.findById(unitId)
                .orElseThrow(() -> new AppException(MeasurementUnitErrorCode.UNIT_NOT_FOUND));
    }

    private static MeasurementUnitAlias newAlias(MeasurementUnit unit, String name, String normalized) {
        MeasurementUnitAlias alias = new MeasurementUnitAlias();
        alias.setUnit(unit);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        return alias;
    }

    private MeasurementUnitAlias save(MeasurementUnitAlias alias) {
        try {
            return aliasRepository.saveAndFlush(alias);
        } catch (DataIntegrityViolationException exception) {
            throw new AppException(MeasurementUnitErrorCode.NAME_ALREADY_IN_USE);
        }
    }

    public static MeasurementUnitAliasResponse toResponse(MeasurementUnitAlias alias) {
        return new MeasurementUnitAliasResponse(alias.getId(), alias.getUnit().getId(), alias.getAlias(),
                alias.getNormalizedAlias(), alias.getCreatedAt());
    }
}
