package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.customer.entity.CustomerAllergen;
import com.manhnv.capstonebakerai.customer.repository.CustomerAllergenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

// Reads what is needed to warn a customer about allergens in ingredients they pick or recipes they are shown.
// Warnings only: nothing is hidden.
@Component
@RequiredArgsConstructor
public class AllergenWarningHelper {

    private static final Comparator<AllergenResponse> BY_NAME =
            Comparator.comparing(AllergenResponse::name, VietnameseOrder.NAME);

    private final IngredientAllergenService ingredientAllergenService;
    private final CustomerAllergenRepository customerAllergenRepository;

    // Allergens the customer declared. Allergens an Admin turned off still count: the customer still has them.
    public Set<UUID> customerAllergenIds(UUID customerId) {
        return customerAllergenRepository.findAllByCustomerId(customerId).stream()
                .map(CustomerAllergen::getAllergenId)
                .collect(Collectors.toSet());
    }

    // ingredient -> its allergens, in one query; ingredients without allergens are absent.
    public Map<UUID, List<AllergenResponse>> byIngredient(Collection<UUID> ingredientIds) {
        return ingredientIds.isEmpty() ? Map.of() : ingredientAllergenService.getByIngredientIds(ingredientIds);
    }

    // The allergens of several ingredients together, each once, sorted by name.
    public static List<AllergenResponse> union(Collection<UUID> ingredientIds, Map<UUID, List<AllergenResponse>> byIngredient) {
        Map<UUID, AllergenResponse> unique = new LinkedHashMap<>();
        for (UUID ingredientId : ingredientIds) {
            byIngredient.getOrDefault(ingredientId, List.of()).forEach(allergen -> unique.putIfAbsent(allergen.id(), allergen));
        }
        return unique.values().stream().sorted(BY_NAME).toList();
    }

    // The part of allergens the customer is allergic to.
    public static List<AllergenResponse> mine(List<AllergenResponse> allergens, Set<UUID> customerAllergenIds) {
        if (customerAllergenIds.isEmpty()) {
            return List.of();
        }
        return allergens.stream().filter(allergen -> customerAllergenIds.contains(allergen.id())).toList();
    }

    public static String names(List<AllergenResponse> allergens) {
        return allergens.stream().map(AllergenResponse::name).collect(Collectors.joining(", "));
    }
}
