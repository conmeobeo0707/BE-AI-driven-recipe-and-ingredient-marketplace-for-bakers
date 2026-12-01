package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.report.dto.response.AdminDashboardSummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.AdminDashboardSummaryResponse.ByRole;
import com.manhnv.capstonebakerai.report.dto.response.AdminDashboardSummaryResponse.Customers;
import com.manhnv.capstonebakerai.report.dto.response.AdminDashboardSummaryResponse.Recipes;
import com.manhnv.capstonebakerai.report.dto.response.AdminDashboardSummaryResponse.StaffAccounts;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    private static final List<Role> STAFF_ROLES = List.of(Role.MANAGER, Role.STAFF, Role.BAKER_STAFF);

    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final RecipeRepository recipeRepository;

    @Override
    @Transactional(readOnly = true)
    public AdminDashboardSummaryResponse getSummary() {
        // User.createdAt is written as UTC LocalDateTime throughout the codebase.
        LocalDateTime sevenDaysAgo = LocalDateTime.now(ZoneOffset.UTC).minusDays(7);

        long customerTotal = customerRepository.count();
        long newCustomers = customerRepository.countByUser_CreatedAtGreaterThanEqual(sevenDaysAgo);

        Map<Role, Long> byRole = new EnumMap<>(Role.class);
        STAFF_ROLES.forEach(role -> byRole.put(role, 0L));
        userRepository.countGroupedByRoleIn(STAFF_ROLES)
                .forEach(row -> byRole.put(row.getRole(), row.getTotal()));
        long staffTotal = byRole.values().stream().mapToLong(Long::longValue).sum();

        long publishedRecipes = recipeRepository.countByRecipeStatus(RecipeStatus.PUBLISHED);

        return new AdminDashboardSummaryResponse(
                new Customers(customerTotal, newCustomers),
                new StaffAccounts(staffTotal, new ByRole(
                        byRole.get(Role.MANAGER),
                        byRole.get(Role.STAFF),
                        byRole.get(Role.BAKER_STAFF)
                )),
                new Recipes(publishedRecipes)
        );
    }
}
