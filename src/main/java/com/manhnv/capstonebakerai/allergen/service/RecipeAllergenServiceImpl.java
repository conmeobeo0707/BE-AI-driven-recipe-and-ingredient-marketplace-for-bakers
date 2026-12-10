package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.repository.IngredientAllergenRepository;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.repository.CustomerAllergenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class RecipeAllergenServiceImpl implements RecipeAllergenService {

    private final IngredientAllergenRepository ingredientAllergenRepository;
    private final CustomerAllergenRepository customerAllergenRepository;
    private final AllergenService allergenService;

    @Override
    @Transactional(readOnly = true)
    public List<AllergenResponse> getByRecipeId(UUID recipeId) {
        Set<UUID> ids = getAllergenIdsByRecipeIds(List.of(recipeId)).getOrDefault(recipeId, Set.of());
        return allergenService.getByIds(ids);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Set<UUID>> getAllergenIdsByRecipeIds(Collection<UUID> recipeIds) {
        if (recipeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Set<UUID>> result = new HashMap<>();
        for (Object[] row : ingredientAllergenRepository.findAllergenIdsByRecipeIds(recipeIds)) {
            result.computeIfAbsent((UUID) row[0], id -> new HashSet<>()).add((UUID) row[1]);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> currentCustomerAllergenIds() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt) || !SecurityUtils.hasAnyRole("CUSTOMER")) {
            return Set.of();
        }
        return new HashSet<>(customerAllergenRepository.findAllergenIdsByUserId(SecurityUtils.getCurrentUserId()));
    }
}
