package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.catalog.mapper.MeasurementUnitAliasMapper;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.MeasurementUnitAliasService;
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

import java.util.Collection;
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
public class MeasurementUnitAliasServiceImpl implements MeasurementUnitAliasService {

    private final MeasurementUnitAliasRepository aliasRepository;
    private final MeasurementUnitRepository unitRepository;
    private final IngredientNormalizer normalizer;

    @Override
    public List<MeasurementUnitAliasResponse> getAliases(UUID unitId) {
        findUnit(unitId);
        return aliasRepository.findAllByUnit_IdOrderByAliasAsc(unitId).stream()
                .map(MeasurementUnitAliasMapper::toDTO).toList();
    }

    @Transactional
    @Override
    public MeasurementUnitAliasResponse add(UUID unitId, SaveMeasurementUnitAliasRequest request) {
        aliasRepository.lockNameRegistry();
        MeasurementUnit unit = findUnit(unitId);
        String name = validName(request.alias());
        String normalized = normalizer.canonical(name);
        ensureAliasAvailable(name, normalized, unitId, null);
        return MeasurementUnitAliasMapper.toDTO(save(newAlias(request, unit, name, normalized)));
    }

    @Transactional
    @Override
    public MeasurementUnitAliasResponse update(UUID unitId, UUID aliasId, SaveMeasurementUnitAliasRequest request) {
        aliasRepository.lockNameRegistry();
        findUnit(unitId);
        MeasurementUnitAlias alias = aliasRepository.findByIdAndUnit_Id(aliasId, unitId)
                .orElseThrow(() -> new AppException(MeasurementUnitErrorCode.ALIAS_NOT_FOUND));
        String name = validName(request.alias());
        String normalized = normalizer.canonical(name);
        ensureAliasAvailable(name, normalized, unitId, aliasId);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        return MeasurementUnitAliasMapper.toDTO(save(alias));
    }

    @Transactional
    @Override
    public void delete(UUID unitId, UUID aliasId) {
        aliasRepository.lockNameRegistry();
        MeasurementUnitAlias alias = aliasRepository.findByIdAndUnit_Id(aliasId, unitId)
                .orElseThrow(() -> new AppException(MeasurementUnitErrorCode.ALIAS_NOT_FOUND));
        aliasRepository.delete(alias);
        aliasRepository.flush();
    }

    @Transactional
    @Override
    public void addAll(MeasurementUnit unit, List<SaveMeasurementUnitAliasRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return;
        }
        aliasRepository.lockNameRegistry();
        Map<String, SaveMeasurementUnitAliasRequest> byName = new LinkedHashMap<>();
        Set<String> repeated = new LinkedHashSet<>();
        for (SaveMeasurementUnitAliasRequest request : requests) {
            String name = validName(request.alias());
            if (byName.putIfAbsent(normalizer.canonical(name), request) != null) {
                repeated.add(name);
            }
        }
        if (!repeated.isEmpty()) {
            MeasurementUnitErrorCode code = MeasurementUnitErrorCode.DUPLICATE_NAMES_IN_REQUEST;
            throw new AppException(code, code.getMessage(), Map.of("names", List.copyOf(repeated)));
        }

        byName.remove(normalizer.canonical(unit.getName()));
        Set<String> conflicts = new LinkedHashSet<>();
        for (MeasurementUnitAlias existing : aliasRepository.findAllByNormalizedAliasIn(byName.keySet())) {
            if (existing.getUnit().getId().equals(unit.getId())) {
                byName.remove(existing.getNormalizedAlias());
            } else {
                conflicts.add(normalizer.tidy(byName.get(existing.getNormalizedAlias()).alias()));
            }
        }
        for (MeasurementUnit other : unitRepository.findAllByOrderByNameAscIdAsc()) {
            SaveMeasurementUnitAliasRequest request = byName.get(normalizer.canonical(other.getName()));
            if (request != null && !other.getId().equals(unit.getId())) {
                conflicts.add(normalizer.tidy(request.alias()));
            }
        }
        if (!conflicts.isEmpty()) {
            throw nameInUse(conflicts);
        }

        byName.forEach((normalized, request) ->
                save(newAlias(request, unit, normalizer.tidy(request.alias()), normalized)));
    }

    @Override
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

    @Override
    public String validName(String name) {
        if (name == null || name.isBlank() || normalizer.tidy(name).length() > 50 || normalizer.canonical(name).isBlank()) {
            throw new AppException(MeasurementUnitErrorCode.INVALID_UNIT_NAME);
        }
        return normalizer.tidy(name);
    }

    @Override
    public void lockNameRegistry() {
        aliasRepository.lockNameRegistry();
    }

    private void ensureAliasAvailable(String name, String normalized, UUID unitId, UUID aliasId) {
        aliasRepository.findByNormalizedAlias(normalized).ifPresent(alias -> {
            if (alias.getId().equals(aliasId)) {
                return;
            }
            if (alias.getUnit().getId().equals(unitId)) {
                throw new AppException(MeasurementUnitErrorCode.ALIAS_ALREADY_EXISTS);
            }
            throw nameInUse(List.of(name));
        });
        if (ownerOfUnitName(normalized).filter(owner -> !owner.equals(unitId)).isPresent()) {
            throw nameInUse(List.of(name));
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

    private static MeasurementUnitAlias newAlias(SaveMeasurementUnitAliasRequest request, MeasurementUnit unit,
                                                 String name, String normalized) {
        MeasurementUnitAlias alias = MeasurementUnitAliasMapper.toEntity(request, unit);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        return alias;
    }

    private MeasurementUnitAlias save(MeasurementUnitAlias alias) {
        try {
            return aliasRepository.saveAndFlush(alias);
        } catch (DataIntegrityViolationException exception) {
            throw nameInUse(List.of(alias.getAlias()));
        }
    }

    /** The names (as the user typed them) go in {@code data.names}, so the app can show which ones are taken. */
    static AppException nameInUse(Collection<String> names) {
        MeasurementUnitErrorCode code = MeasurementUnitErrorCode.NAME_ALREADY_IN_USE;
        return new AppException(code, code.getMessage(), Map.of("names", List.copyOf(names)));
    }
}
