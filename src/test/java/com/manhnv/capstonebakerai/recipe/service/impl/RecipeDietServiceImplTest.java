package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.enums.DietPreference;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

/**
 * Unit test cases for RecipeDietServiceImpl. Each nested class is one sheet in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
class RecipeDietServiceImplTest {

    @Mock RecipeIngredientRepository recipeIngredientRepository;
    @Mock CustomerRepository customerRepository;
    @InjectMocks RecipeDietServiceImpl service;

    private final UUID userId = UUID.randomUUID();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void signIn(String role) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject(userId.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /** Sheet "GetRecipeVegetarianStatus": getStatusByRecipeIds. */
    @Nested
    class GetRecipeVegetarianStatus {

        // UTCID01
        @Test
        void severalRecipes_shouldCombineTheirIngredientsAndGiveUnknownToRecipesWithoutIngredients() {
            UUID flan = UUID.randomUUID();
            UUID pannaCotta = UUID.randomUUID();
            UUID cake = UUID.randomUUID();
            UUID empty = UUID.randomUUID();
            List<UUID> ids = List.of(flan, pannaCotta, cake, empty);
            when(recipeIngredientRepository.findVegetarianStatusesByRecipeIds(ids)).thenReturn(List.of(
                    new Object[]{flan, VegetarianStatus.VEGETARIAN},
                    new Object[]{flan, VegetarianStatus.VEGETARIAN},
                    new Object[]{pannaCotta, VegetarianStatus.VEGETARIAN},
                    new Object[]{pannaCotta, VegetarianStatus.NON_VEGETARIAN},
                    new Object[]{cake, VegetarianStatus.VEGETARIAN},
                    new Object[]{cake, VegetarianStatus.UNKNOWN}));

            assertThat(service.getStatusByRecipeIds(ids)).containsExactly(
                    entry(flan, VegetarianStatus.VEGETARIAN),
                    entry(pannaCotta, VegetarianStatus.NON_VEGETARIAN),
                    entry(cake, VegetarianStatus.UNKNOWN),
                    entry(empty, VegetarianStatus.UNKNOWN));
        }

        // UTCID02
        @Test
        void oneRecipe_shouldGiveItsStatusAndUnknownWhenItHasNoIngredient() {
            UUID flan = UUID.randomUUID();
            UUID empty = UUID.randomUUID();
            when(recipeIngredientRepository.findVegetarianStatusesByRecipeIds(List.of(flan))).thenReturn(List.<Object[]>of(
                    new Object[]{flan, VegetarianStatus.VEGETARIAN}));

            assertThat(service.getStatusByRecipeId(flan)).isEqualTo(VegetarianStatus.VEGETARIAN);
            assertThat(service.getStatusByRecipeId(empty)).isEqualTo(VegetarianStatus.UNKNOWN);
        }

        // UTCID03
        @Test
        void noRecipe_shouldNotQuery() {
            assertThat(service.getStatusByRecipeIds(List.of())).isEmpty();
            verifyNoInteractions(recipeIngredientRepository);
        }
    }

    /** Sheet "IsCurrentCustomerVegetarian": currentCustomerVegetarian. */
    @Nested
    class IsCurrentCustomerVegetarian {

        // UTCID01
        @Test
        void vegetarianCustomer_shouldBeTrue() {
            signIn("CUSTOMER");
            Customer customer = new Customer();
            customer.setDietPreference(DietPreference.LACTO_OVO_VEGETARIAN);
            when(customerRepository.findByUserId(userId)).thenReturn(Optional.of(customer));

            assertThat(service.currentCustomerVegetarian()).isTrue();
        }

        // UTCID02
        @Test
        void customerWithNoneOrNullDietOrNoProfile_shouldBeFalse() {
            signIn("CUSTOMER");
            Customer nullDiet = new Customer();
            nullDiet.setDietPreference(null);
            when(customerRepository.findByUserId(userId))
                    .thenReturn(Optional.of(new Customer()), Optional.of(nullDiet), Optional.empty());

            assertThat(service.currentCustomerVegetarian()).isFalse();
            assertThat(service.currentCustomerVegetarian()).isFalse();
            assertThat(service.currentCustomerVegetarian()).isFalse();
        }

        // UTCID03
        @Test
        void guestOrStaff_shouldBeFalseWithoutLookingUpACustomer() {
            assertThat(service.currentCustomerVegetarian()).isFalse();
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("anonymous", null, List.of()));
            assertThat(service.currentCustomerVegetarian()).isFalse();
            signIn("BAKER_STAFF");
            assertThat(service.currentCustomerVegetarian()).isFalse();
            verify(customerRepository, never()).findByUserId(any());
        }
    }
}
