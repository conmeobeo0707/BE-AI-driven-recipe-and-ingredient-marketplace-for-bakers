package com.manhnv.capstonebakerai.allergen.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.repository.IngredientAllergenRepository;
import com.manhnv.capstonebakerai.customer.repository.CustomerAllergenRepository;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for RecipeAllergenServiceImpl.
 * UTCID numbers match sheets "GetRecipeAllergens", "GetAllergensByRecipes" and "GetMyAllergenIds" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class RecipeAllergenServiceImplTest {

    @Mock IngredientAllergenRepository ingredientAllergenRepository;
    @Mock CustomerAllergenRepository customerAllergenRepository;
    @Mock AllergenService allergenService;

    @InjectMocks RecipeAllergenServiceImpl service;

    private final UUID cake = UUID.randomUUID();
    private final UUID bread = UUID.randomUUID();
    private final UUID gluten = UUID.randomUUID();
    private final UUID milk = UUID.randomUUID();

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private static Object[] row(UUID recipeId, UUID allergenId) {
        return new Object[]{recipeId, allergenId};
    }

    @Nested
    class GetRecipeAllergens {

        @Test
        void GetRecipeAllergens_UTCID01() {
            // Recipe has allergens through its ingredients -> catalog entries for those ids
            when(ingredientAllergenRepository.findAllergenIdsByRecipeIds(List.of(cake)))
                    .thenReturn(List.of(row(cake, gluten), row(cake, milk)));
            List<AllergenResponse> expected = List.of(new AllergenResponse(gluten, "Gluten", null, true),
                    new AllergenResponse(milk, "Sữa", null, true));
            when(allergenService.getByIds(Set.of(gluten, milk))).thenReturn(expected);

            assertThat(service.getByRecipeId(cake)).isEqualTo(expected);
        }

        @Test
        void GetRecipeAllergens_UTCID02() {
            // No ingredient of the recipe has an allergen -> empty id set is passed on
            when(ingredientAllergenRepository.findAllergenIdsByRecipeIds(List.of(cake))).thenReturn(List.of());
            when(allergenService.getByIds(Set.of())).thenReturn(List.of());

            assertThat(service.getByRecipeId(cake)).isEmpty();
        }
    }

    @Nested
    class GetAllergensByRecipes {

        @Test
        void GetAllergensByRecipes_UTCID01() {
            // Rows are grouped per recipe
            when(ingredientAllergenRepository.findAllergenIdsByRecipeIds(List.of(cake, bread)))
                    .thenReturn(List.of(row(cake, gluten), row(cake, milk), row(bread, gluten)));

            Map<UUID, Set<UUID>> result = service.getAllergenIdsByRecipeIds(List.of(cake, bread));

            assertThat(result).containsOnly(Map.entry(cake, Set.of(gluten, milk)), Map.entry(bread, Set.of(gluten)));
        }

        @Test
        void GetAllergensByRecipes_UTCID02() {
            // Recipes without allergens are absent from the map
            when(ingredientAllergenRepository.findAllergenIdsByRecipeIds(List.of(cake, bread)))
                    .thenReturn(List.<Object[]>of(row(cake, gluten)));

            assertThat(service.getAllergenIdsByRecipeIds(List.of(cake, bread))).containsOnlyKeys(cake);
        }

        @Test
        void GetAllergensByRecipes_UTCID03() {
            // Empty input -> no query
            assertThat(service.getAllergenIdsByRecipeIds(List.of())).isEmpty();
            verifyNoInteractions(ingredientAllergenRepository);
        }
    }

    @Nested
    class GetMyAllergenIds {

        @Test
        void GetMyAllergenIds_UTCID01() {
            // Logged-in customer -> their allergen ids
            UUID userId = UUID.randomUUID();
            TestAuth.login(userId, "ROLE_CUSTOMER");
            when(customerAllergenRepository.findAllergenIdsByUserId(userId)).thenReturn(List.of(gluten, milk));

            assertThat(service.currentCustomerAllergenIds()).containsExactlyInAnyOrder(gluten, milk);
        }

        @Test
        void GetMyAllergenIds_UTCID02() {
            // Anonymous caller -> empty, no query
            TestAuth.anonymous();

            assertThat(service.currentCustomerAllergenIds()).isEmpty();
            verifyNoInteractions(customerAllergenRepository);
        }

        @Test
        void GetMyAllergenIds_UTCID03() {
            // Staff caller -> empty, no query
            TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");

            assertThat(service.currentCustomerAllergenIds()).isEmpty();
            verify(customerAllergenRepository, never()).findAllergenIdsByUserId(any());
        }

        @Test
        void GetMyAllergenIds_UTCID04() {
            // Authenticated without a JWT principal -> empty
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "user", null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

            assertThat(service.currentCustomerAllergenIds()).isEmpty();
            verifyNoInteractions(customerAllergenRepository);
        }
    }
}
