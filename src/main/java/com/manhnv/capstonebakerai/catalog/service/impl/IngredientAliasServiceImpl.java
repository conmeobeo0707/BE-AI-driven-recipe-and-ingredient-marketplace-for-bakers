package com.manhnv.capstonebakerai.catalog.service.impl;

import com.manhnv.capstonebakerai.catalog.mapper.IngredientAliasMapper;
import com.manhnv.capstonebakerai.catalog.service.IngredientAliasService;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.dto.response.IngredientAliasResponse;
import com.manhnv.capstonebakerai.catalog.dto.request.SaveIngredientAliasRequest;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.exception.IngredientAliasErrorCode;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

// Ingredient names and aliases share one name space: a normalized name belongs to at most one ingredient,
// whether it is that ingredient's own name or one of its aliases.
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IngredientAliasServiceImpl implements IngredientAliasService {

    private final IngredientAliasRepository aliasRepository;
    private final IngredientRepository ingredientRepository;
    private final IngredientNormalizer normalizer;

    @Override
    public List<IngredientAliasResponse> getAliases(UUID ingredientId) {
        findIngredient(ingredientId);
        return aliasRepository.findAllByIngredient_IdOrderByAliasAsc(ingredientId).stream()
                .map(IngredientAliasMapper::toDTO).toList();
    }

    @Transactional
    @Override
    public IngredientAliasResponse add(UUID ingredientId, SaveIngredientAliasRequest request) {
        aliasRepository.lockNameRegistry();
        Ingredient ingredient = findIngredient(ingredientId);
        String name = validName(request.alias());
        String normalized = normalizer.canonical(name);
        ensureAliasAvailable(name, normalized, ingredientId, null);
        return IngredientAliasMapper.toDTO(save(newAlias(request, ingredient, name, normalized)));
    }

    @Transactional
    @Override
    public IngredientAliasResponse update(UUID ingredientId, UUID aliasId, SaveIngredientAliasRequest request) {
        aliasRepository.lockNameRegistry();
        findIngredient(ingredientId);
        IngredientAlias alias = aliasRepository.findByIdAndIngredient_Id(aliasId, ingredientId)
                .orElseThrow(() -> new AppException(IngredientAliasErrorCode.ALIAS_NOT_FOUND));
        String name = validName(request.alias());
        String normalized = normalizer.canonical(name);
        ensureAliasAvailable(name, normalized, ingredientId, aliasId);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        alias.setLanguageCode(languageCode(request.languageCode()));
        return IngredientAliasMapper.toDTO(save(alias));
    }

    @Transactional
    @Override
    public void delete(UUID ingredientId, UUID aliasId) {
        aliasRepository.lockNameRegistry();
        IngredientAlias alias = aliasRepository.findByIdAndIngredient_Id(aliasId, ingredientId)
                .orElseThrow(() -> new AppException(IngredientAliasErrorCode.ALIAS_NOT_FOUND));
        aliasRepository.delete(alias);
        aliasRepository.flush();
    }

    // Used when an ingredient or a recipe is saved together with new names for an ingredient.
    // Names the ingredient already has are skipped; a name owned by another ingredient fails the whole save.
    @Transactional
    @Override
    public List<IngredientAliasResponse> addAll(Ingredient ingredient, List<SaveIngredientAliasRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        aliasRepository.lockNameRegistry();
        Map<String, SaveIngredientAliasRequest> byName = new LinkedHashMap<>();
        Set<String> repeated = new LinkedHashSet<>();
        for (SaveIngredientAliasRequest request : requests) {
            String name = validName(request.alias());
            if (byName.putIfAbsent(normalizer.canonical(name), request) != null) {
                repeated.add(name);
            }
        }
        if (!repeated.isEmpty()) {
            IngredientAliasErrorCode code = IngredientAliasErrorCode.DUPLICATE_NAMES_IN_REQUEST;
            throw new AppException(code, code.getMessage(), Map.of("names", List.copyOf(repeated)));
        }

        byName.remove(normalizer.canonical(ingredient.getName()));
        Set<String> conflicts = new LinkedHashSet<>();
        for (IngredientAlias existing : aliasRepository.findAllByNormalizedAliasIn(byName.keySet())) {
            if (existing.getIngredient().getId().equals(ingredient.getId())) {
                byName.remove(existing.getNormalizedAlias());
            } else {
                conflicts.add(byName.get(existing.getNormalizedAlias()).alias().trim());
            }
        }
        for (Ingredient other : ingredientRepository.findAllByOrderByNameAscIdAsc()) {
            SaveIngredientAliasRequest request = byName.get(normalizer.canonical(other.getName()));
            if (request != null && !other.getId().equals(ingredient.getId())) {
                conflicts.add(request.alias().trim());
            }
        }
        if (!conflicts.isEmpty()) {
            throw nameInUse(conflicts);
        }

        List<IngredientAliasResponse> saved = new ArrayList<>();
        byName.forEach((normalized, request) -> saved.add(IngredientAliasMapper.toDTO(
                save(newAlias(request, ingredient, normalizer.tidy(request.alias()), normalized)))));
        return saved;
    }

    // An ingredient's own name may not be another ingredient's name or alias. Callers hold lockNameRegistry().
    @Override
    public void ensureIngredientNameAvailable(String normalized, UUID ingredientId) {
        aliasRepository.findByNormalizedAlias(normalized).ifPresent(alias -> {
            if (!alias.getIngredient().getId().equals(ingredientId)) {
                throw new AppException(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
            }
        });
        if (ownerOfIngredientName(normalized).filter(owner -> !owner.equals(ingredientId)).isPresent()) {
            throw new AppException(IngredientAliasErrorCode.NAME_ALREADY_IN_USE);
        }
    }

    @Override
    public String validName(String name) {
        if (name == null || name.isBlank() || normalizer.tidy(name).length() > 150 || normalizer.canonical(name).isBlank()) {
            throw new AppException(IngredientAliasErrorCode.INVALID_INGREDIENT_NAME);
        }
        return normalizer.tidy(name);
    }

    @Override
    public void lockNameRegistry() {
        aliasRepository.lockNameRegistry();
    }

    private void ensureAliasAvailable(String name, String normalized, UUID ingredientId, UUID aliasId) {
        aliasRepository.findByNormalizedAlias(normalized).ifPresent(alias -> {
            if (alias.getId().equals(aliasId)) {
                return;
            }
            if (alias.getIngredient().getId().equals(ingredientId)) {
                throw new AppException(IngredientAliasErrorCode.ALIAS_ALREADY_EXISTS);
            }
            throw nameInUse(List.of(name));
        });
        if (ownerOfIngredientName(normalized).filter(owner -> !owner.equals(ingredientId)).isPresent()) {
            throw nameInUse(List.of(name));
        }
    }

    private Optional<UUID> ownerOfIngredientName(String normalized) {
        return ingredientRepository.findAllByOrderByNameAscIdAsc().stream()
                .filter(ingredient -> normalized.equals(normalizer.canonical(ingredient.getName())))
                .map(Ingredient::getId)
                .findFirst();
    }

    private Ingredient findIngredient(UUID ingredientId) {
        return ingredientRepository.findById(ingredientId)
                .orElseThrow(() -> new AppException(IngredientAliasErrorCode.INGREDIENT_NOT_FOUND));
    }

    private static IngredientAlias newAlias(SaveIngredientAliasRequest request, Ingredient ingredient,
                                            String name, String normalized) {
        IngredientAlias alias = IngredientAliasMapper.toEntity(request, ingredient);
        alias.setAlias(name);
        alias.setNormalizedAlias(normalized);
        alias.setLanguageCode(languageCode(request.languageCode()));
        return alias;
    }

    private static String languageCode(String value) {
        return value == null || value.isBlank() ? null : value.toLowerCase(Locale.ROOT);
    }

    private IngredientAlias save(IngredientAlias alias) {
        try {
            return aliasRepository.saveAndFlush(alias);
        } catch (DataIntegrityViolationException exception) {
            throw nameInUse(List.of(alias.getAlias()));
        }
    }

    /** The names (as the user typed them) go in {@code data.names}, so the app can show which ones are taken. */
    static AppException nameInUse(Collection<String> names) {
        IngredientAliasErrorCode code = IngredientAliasErrorCode.NAME_ALREADY_IN_USE;
        return new AppException(code, code.getMessage(), Map.of("names", List.copyOf(names)));
    }
}
