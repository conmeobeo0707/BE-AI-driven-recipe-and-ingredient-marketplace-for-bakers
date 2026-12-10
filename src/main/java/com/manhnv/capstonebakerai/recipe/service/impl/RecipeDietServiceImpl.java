package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeDietService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecipeDietServiceImpl implements RecipeDietService {

    private final RecipeIngredientRepository recipeIngredientRepository;
    private final CustomerRepository customerRepository;

    @Override
    @Transactional(readOnly = true)
    public VegetarianStatus getStatusByRecipeId(UUID recipeId) {
        return getStatusByRecipeIds(List.of(recipeId)).get(recipeId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, VegetarianStatus> getStatusByRecipeIds(Collection<UUID> recipeIds) {
        if (recipeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<VegetarianStatus>> statuses = new HashMap<>();
        for (Object[] row : recipeIngredientRepository.findVegetarianStatusesByRecipeIds(recipeIds)) {
            statuses.computeIfAbsent((UUID) row[0], id -> new ArrayList<>()).add((VegetarianStatus) row[1]);
        }
        Map<UUID, VegetarianStatus> result = new LinkedHashMap<>();
        for (UUID recipeId : recipeIds) {
            result.put(recipeId, VegetarianStatus.ofRecipe(statuses.getOrDefault(recipeId, List.of())));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean currentCustomerVegetarian() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt) || !SecurityUtils.hasAnyRole("CUSTOMER")) {
            return false;
        }
        return customerRepository.findByUserId(SecurityUtils.getCurrentUserId())
                .map(Customer::isVegetarian)
                .orElse(false);
    }
}
