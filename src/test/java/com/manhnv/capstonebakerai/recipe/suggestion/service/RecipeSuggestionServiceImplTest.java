package com.manhnv.capstonebakerai.recipe.suggestion.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenWarningHelper;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.suggestion.dto.RecipeSuggestionItem;
import com.manhnv.capstonebakerai.recipe.suggestion.dto.RecipeSuggestionResponse;
import com.manhnv.capstonebakerai.recipe.suggestion.exception.RecipeSuggestionErrorCode;
import com.manhnv.capstonebakerai.recipe.suggestion.repository.RecipeIngredientMatch;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for RecipeSuggestionServiceImpl.suggest (recipes ranked by ingredient coverage).
 * UTCID numbers match sheet "SuggestRecipes" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class RecipeSuggestionServiceImplTest {

    private static final String COVERAGE_WARNING = "Coverage compares ingredient types only; quantities are not checked.";
    private static final String NO_MATCH_WARNING = "No published recipe matched this selection.";

    @Mock CustomerRepository customerRepository;
    @Mock IngredientRepository ingredientRepository;
    @Mock RecipeRepository recipeRepository;
    @Mock AllergenWarningHelper allergenWarningHelper;

    @InjectMocks RecipeSuggestionServiceImpl recipeSuggestionService;

    private final UUID userId = UUID.randomUUID();
    private final Ingredient flour = ingredient("Bột mì");
    private final Ingredient sugar = ingredient("Đường");
    private final Ingredient egg = ingredient("Trứng gà");
    private final Ingredient butter = ingredient("Bơ");
    private final Ingredient salt = ingredient("Muối");
    private final Ingredient yeast = ingredient("Men nở");
    private final Ingredient milk = ingredient("Sữa tươi");
    private final Ingredient apple = ingredient("Táo");

    @BeforeEach
    void authenticateAsCustomer() {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject(userId.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // ---------- helpers ----------

    private static Ingredient ingredient(String name) {
        return Ingredient.builder().id(UUID.randomUUID()).name(name).build();
    }

    private static Recipe recipe(String title, Ingredient... ingredients) {
        List<RecipeIngredient> lines = Arrays.stream(ingredients)
                .map(ingredient -> RecipeIngredient.builder().ingredient(ingredient).build())
                .toList();
        return Recipe.builder().id(UUID.randomUUID()).title(title).ingredients(lines).build();
    }

    private static RecipeIngredientMatch match(Recipe recipe) {
        return new RecipeIngredientMatch() {
            @Override public UUID getRecipeId() { return recipe.getId(); }
            @Override public Long getMatchedCount() { return 1L; }
        };
    }

    private void givenCustomer() {
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(new Customer()));
    }

    /** The selected ingredients exist. */
    private void givenSharedIngredients(Ingredient... ingredients) {
        when(ingredientRepository.findAllById(any())).thenReturn(List.of(ingredients));
    }

    /** Published recipes that use at least one selected ingredient. */
    private void givenPublishedRecipes(Recipe... recipes) {
        when(recipeRepository.findIngredientMatches(eq(RecipeStatus.PUBLISHED), any()))
                .thenReturn(Arrays.stream(recipes).map(RecipeSuggestionServiceImplTest::match).toList());
        when(recipeRepository.findSuggestionRecipesWithIngredients(any(), eq(RecipeStatus.PUBLISHED)))
                .thenReturn(List.of(recipes));
    }

    private static List<UUID> ids(Ingredient... ingredients) {
        return Arrays.stream(ingredients).map(Ingredient::getId).toList();
    }

    private static void assertAppException(ThrowingCallable call, ErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    private void assertRejectedBeforeQuerying(ThrowingCallable call, ErrorCode errorCode) {
        assertAppException(call, errorCode);
        verifyNoInteractions(customerRepository, ingredientRepository, recipeRepository);
    }

    // UTCID01
    @Test
    void suggest_threeIngredientsDefaultLimit_shouldReturnTop3ByCoverage() {
        givenCustomer();
        givenSharedIngredients(flour, sugar, egg);
        Recipe spongeCake = recipe("Bánh bông lan", flour, sugar, egg, butter);
        Recipe cookie = recipe("Bánh quy", flour, sugar);
        Recipe bread = recipe("Bánh mì", flour, salt, yeast);
        Recipe flan = recipe("Bánh flan", egg, milk);
        givenPublishedRecipes(spongeCake, cookie, bread, flan);

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour, sugar, egg), null);

        assertThat(response.selectedIngredients())
                .extracting(RecipeSuggestionResponse.SelectedIngredient::ingredientName)
                .containsExactly("Bột mì", "Đường", "Trứng gà");
        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title)
                .containsExactly("Bánh quy", "Bánh bông lan", "Bánh flan");
        assertThat(response.recipes()).extracting(RecipeSuggestionItem::coverage).containsExactly(1.0, 0.75, 0.5);
        RecipeSuggestionItem sponge = response.recipes().get(1);
        assertThat(sponge.matchedIngredientCount()).isEqualTo(3);
        assertThat(sponge.totalIngredientCount()).isEqualTo(4);
        // Names are sorted with String.CASE_INSENSITIVE_ORDER (Unicode order), so "Đ" comes after "T".
        assertThat(sponge.matchedIngredients()).containsExactly("Bột mì", "Trứng gà", "Đường");
        assertThat(sponge.missingIngredients()).containsExactly("Bơ");
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING);
    }

    // UTCID02
    @Test
    void suggest_sameCoverage_shouldOrderByMatchedCountThenTitle() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        Recipe cookie = recipe("Cookie", flour, sugar, butter, egg);   // 2/4
        Recipe bread = recipe("Bread", flour, salt);                    // 1/2
        Recipe applePie = recipe("Apple pie", flour, apple);           // 1/2
        givenPublishedRecipes(bread, cookie, applePie);

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour, sugar), 5);

        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title)
                .containsExactly("Cookie", "Apple pie", "Bread");
        assertThat(response.recipes()).extracting(RecipeSuggestionItem::coverage).containsOnly(0.5);
    }

    // UTCID03
    @Test
    void suggest_limitOne_shouldReturnOnlyBestRecipe() {
        givenCustomer();
        givenSharedIngredients(flour, sugar, egg);
        givenPublishedRecipes(recipe("Bánh bông lan", flour, sugar, egg, butter), recipe("Bánh quy", flour, sugar));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour, sugar, egg), 1);

        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title).containsExactly("Bánh quy");
    }

    // UTCID04
    @Test
    void suggest_noPublishedRecipeMatches_shouldReturnEmptyListWithWarning() {
        givenCustomer();
        givenSharedIngredients(apple);
        when(recipeRepository.findIngredientMatches(eq(RecipeStatus.PUBLISHED), any())).thenReturn(List.of());

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(apple), null);

        assertThat(response.recipes()).isEmpty();
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING, NO_MATCH_WARNING);
        verify(recipeRepository, never()).findSuggestionRecipesWithIngredients(any(), any());
    }

    // UTCID05
    @Test
    void suggest_recipesWithoutIngredientsOrMatches_shouldBeSkipped() {
        givenCustomer();
        givenSharedIngredients(flour);
        Recipe empty = Recipe.builder().id(UUID.randomUUID()).title("Draft-like recipe").ingredients(List.of()).build();
        Recipe unrelated = recipe("Bánh flan", egg, milk);
        Recipe bread = recipe("Bánh mì", flour, salt, yeast);
        givenPublishedRecipes(empty, unrelated, bread);

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour), null);

        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title).containsExactly("Bánh mì");
    }

    // UTCID06
    @Test
    void suggest_duplicateIngredientIds_shouldBeMergedKeepingInputOrder() {
        givenCustomer();
        givenSharedIngredients(sugar, flour);
        when(recipeRepository.findIngredientMatches(eq(RecipeStatus.PUBLISHED), any())).thenReturn(List.of());

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                List.of(flour.getId(), flour.getId(), sugar.getId()), null);

        assertThat(response.selectedIngredients())
                .extracting(RecipeSuggestionResponse.SelectedIngredient::ingredientName)
                .containsExactly("Bột mì", "Đường");
        verify(ingredientRepository).findAllById(new LinkedHashSet<>(List.of(flour.getId(), sugar.getId())));
    }

    // UTCID07
    @Test
    void suggest_exactly20Ingredients_shouldBeAccepted() {
        givenCustomer();
        Ingredient[] twenty = IntStream.range(0, 20).mapToObj(i -> ingredient("Ingredient " + i)).toArray(Ingredient[]::new);
        givenSharedIngredients(twenty);
        when(recipeRepository.findIngredientMatches(eq(RecipeStatus.PUBLISHED), any())).thenReturn(List.of());

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(twenty), 5);

        assertThat(response.selectedIngredients()).hasSize(20);
    }

    // UTCID08
    @Test
    void suggest_21Ingredients_shouldThrowInvalidSelection() {
        List<UUID> ids = IntStream.range(0, 21).mapToObj(i -> UUID.randomUUID()).toList();

        assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(ids, null),
                RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
    }

    // UTCID09
    @Test
    void suggest_nullIngredientList_shouldThrowInvalidSelection() {
        assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(null, null),
                RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
    }

    // UTCID10
    @Test
    void suggest_emptyIngredientList_shouldThrowInvalidSelection() {
        assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(List.of(), null),
                RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
    }

    // UTCID11
    @Test
    void suggest_listContainingNull_shouldThrowInvalidSelection() {
        List<UUID> ids = Arrays.asList(flour.getId(), null);

        assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(ids, null),
                RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
    }

    // UTCID12
    @Test
    void suggest_limitZero_shouldThrowInvalidLimit() {
        assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(ids(flour), 0),
                RecipeSuggestionErrorCode.INVALID_SUGGESTION_LIMIT);
    }

    // UTCID13
    @Test
    void suggest_limitSix_shouldThrowInvalidLimit() {
        assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(ids(flour), 6),
                RecipeSuggestionErrorCode.INVALID_SUGGESTION_LIMIT);
    }

    // UTCID14
    @Test
    void suggest_userWithoutCustomerProfile_shouldThrowProfileNotFound() {
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        assertAppException(() -> recipeSuggestionService.suggest(ids(flour), null),
                CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
        verifyNoInteractions(ingredientRepository, recipeRepository);
    }

    // UTCID15
    @Test
    void suggest_unknownIngredientId_shouldThrowInvalidSelection() {
        givenCustomer();
        givenSharedIngredients(flour);

        assertAppException(() -> recipeSuggestionService.suggest(List.of(flour.getId(), UUID.randomUUID()), null),
                RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        verifyNoInteractions(recipeRepository);
    }

    // ---------- allergens (warning only) ----------

    private final AllergenResponse gluten = new AllergenResponse(UUID.randomUUID(), "Gluten", null, true);
    private final AllergenResponse dairy = new AllergenResponse(UUID.randomUUID(), "Sữa", null, true);

    private void givenAllergens(Map<UUID, List<AllergenResponse>> byIngredient, Set<UUID> mine) {
        when(allergenWarningHelper.byIngredient(any())).thenReturn(byIngredient);
        when(allergenWarningHelper.customerAllergenIds(any())).thenReturn(mine);
    }

    // UTCID16
    @Test
    void suggest_missingIngredientWithMyAllergen_shouldWarnButKeepTheRecipe() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        Recipe cookie = recipe("Bánh quy bơ", flour, sugar, butter);
        givenPublishedRecipes(cookie);
        givenAllergens(Map.of(flour.getId(), List.of(gluten), butter.getId(), List.of(dairy)), Set.of(dairy.id()));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour, sugar), null);

        RecipeSuggestionItem item = response.recipes().get(0);
        assertThat(item.title()).isEqualTo("Bánh quy bơ");
        assertThat(item.allergens()).containsExactly(gluten, dairy);
        assertThat(item.myAllergenWarnings()).containsExactly(dairy);
        assertThat(response.selectedIngredients()).allSatisfy(selected -> assertThat(selected.myAllergenWarnings()).isEmpty());
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING,
                "1 suggested recipe(s) contain your allergens; see myAllergenWarnings.");
    }

    // UTCID17
    @Test
    void suggest_selectedIngredientWithMyAllergen_shouldWarnAboutTheIngredient() {
        givenCustomer();
        givenSharedIngredients(butter, sugar);
        givenPublishedRecipes(recipe("Kẹo đường", sugar));
        givenAllergens(Map.of(butter.getId(), List.of(dairy)), Set.of(dairy.id()));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(butter, sugar), null);

        RecipeSuggestionResponse.SelectedIngredient selectedButter = response.selectedIngredients().get(0);
        assertThat(selectedButter.allergens()).containsExactly(dairy);
        assertThat(selectedButter.myAllergenWarnings()).containsExactly(dairy);
        assertThat(response.selectedIngredients().get(1).allergens()).isEmpty();
        assertThat(response.recipes()).singleElement()
                .satisfies(item -> assertThat(item.myAllergenWarnings()).isEmpty());
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING,
                "Selected ingredient \"Bơ\" contains your allergens: Sữa.");
    }

    // UTCID18
    @Test
    void suggest_customerWithoutAllergens_shouldListAllergensWithoutWarnings() {
        givenCustomer();
        givenSharedIngredients(flour, butter);
        givenPublishedRecipes(recipe("Bánh quy bơ", flour, butter));
        givenAllergens(Map.of(flour.getId(), List.of(gluten), butter.getId(), List.of(dairy)), Set.of());

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour, butter), null);

        assertThat(response.recipes().get(0).allergens()).containsExactly(gluten, dairy);
        assertThat(response.recipes().get(0).myAllergenWarnings()).isEmpty();
        assertThat(response.selectedIngredients()).allSatisfy(selected -> assertThat(selected.myAllergenWarnings()).isEmpty());
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING);
    }
}
