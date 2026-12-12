package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.entity.IngredientAllergen;
import com.manhnv.capstonebakerai.allergen.exception.AllergenErrorCode;
import com.manhnv.capstonebakerai.allergen.repository.IngredientAllergenRepository;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class IngredientAllergenServiceImpl implements IngredientAllergenService {

    private final IngredientAllergenRepository repository;
    private final AllergenService allergenService;

    @Override
    @Transactional(readOnly = true)
    public List<AllergenResponse> getByIngredientId(UUID ingredientId) {
        return allergenService.getByIds(currentIds(ingredientId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<AllergenResponse>> getByIngredientIds(Collection<UUID> ingredientIds) {
        if (ingredientIds.isEmpty()) {
            return Map.of();
        }
        List<IngredientAllergen> links = repository.findAllByIngredientIdIn(ingredientIds);
        if (links.isEmpty()) {
            return Map.of();
        }
        // returns the allergens sorted by name, each ingredient's list keeps that order.
        Map<UUID, AllergenResponse> allergens = allergenService.getByIds(links.stream()
                        .map(IngredientAllergen::getAllergenId)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(AllergenResponse::id, Function.identity()));
        Map<UUID, Set<UUID>> idsByIngredient = links.stream().collect(Collectors.groupingBy(
                IngredientAllergen::getIngredientId,
                Collectors.mapping(IngredientAllergen::getAllergenId, Collectors.toSet())));

        Map<UUID, List<AllergenResponse>> result = new HashMap<>();
        idsByIngredient.forEach((ingredientId, ids) -> result.put(ingredientId, allergens.values().stream()
                .filter(allergen -> ids.contains(allergen.id()))
                .sorted(Comparator.comparing(AllergenResponse::name, VietnameseOrder.NAME))
                .toList()));
        return result;
    }

    @Override
    @Transactional
    public void replace(UUID ingredientId, Set<UUID> allergenIds) {
        // Same rule as a customer's allergens: an allergen an Admin turned off stays on the
        // ingredients that already had it, but it cannot be added to another one.
        Set<UUID> addedIds = new HashSet<>(allergenIds);
        addedIds.removeAll(currentIds(ingredientId));
        if (allergenService.getActiveByIds(addedIds).size() != addedIds.size()) {
            throw new AppException(AllergenErrorCode.INVALID_ALLERGEN_SELECTION);
        }
        repository.deleteAllByIngredientId(ingredientId);
        repository.flush();
        repository.saveAll(allergenIds.stream()
                .map(allergenId -> new IngredientAllergen(ingredientId, allergenId))
                .toList());
    }

    @Override
    @Transactional
    public void removeAll(UUID ingredientId) {
        repository.deleteAllByIngredientId(ingredientId);
    }

    private Set<UUID> currentIds(UUID ingredientId) {
        return repository.findAllByIngredientId(ingredientId).stream()
                .map(IngredientAllergen::getAllergenId)
                .collect(Collectors.toSet());
    }
}
