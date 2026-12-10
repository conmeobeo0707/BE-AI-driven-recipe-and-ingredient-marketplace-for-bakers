package com.manhnv.capstonebakerai.suggestion.service;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.customer.enums.DietPreference;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenWarningHelper;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionItem.IngredientCheck;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionItem.Status;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionRequest;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionRequest.IngredientAmount;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionItem;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionResponse;
import com.manhnv.capstonebakerai.suggestion.exception.RecipeSuggestionErrorCode;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientMatch;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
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
    @Mock MeasurementUnitRepository unitRepository;
    @Spy UnitConverter unitConverter = new UnitConverter(new IngredientNormalizer());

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
    void suggest_defaultLimitOrLimitOne_shouldReturnTopRecipesByCoverage() {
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

        RecipeSuggestionResponse best = recipeSuggestionService.suggest(ids(flour, sugar, egg), 1);

        assertThat(best.recipes()).extracting(RecipeSuggestionItem::title).containsExactly("Bánh quy");
    }

    // UTCID02
    @Test
    void suggest_sameCoverage_shouldOrderByMatchedCountThenTitleAndSkipUnrelatedRecipes() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        Recipe cookie = recipe("Cookie", flour, sugar, butter, egg);   // 2/4
        Recipe bread = recipe("Bread", flour, salt);                    // 1/2
        Recipe applePie = recipe("Apple pie", flour, apple);           // 1/2
        Recipe empty = Recipe.builder().id(UUID.randomUUID()).title("Draft-like recipe").ingredients(List.of()).build();
        Recipe unrelated = recipe("Bánh flan", egg, milk);
        givenPublishedRecipes(bread, empty, cookie, unrelated, applePie);

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(flour, sugar), 5);

        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title)
                .containsExactly("Cookie", "Apple pie", "Bread");
        assertThat(response.recipes()).extracting(RecipeSuggestionItem::coverage).containsOnly(0.5);
    }

    // UTCID03
    @Test
    void suggest_duplicateIdsAndNoRecipeMatch_shouldMergeIdsAndReturnEmptyListWithWarning() {
        givenCustomer();
        givenSharedIngredients(sugar, flour);
        when(recipeRepository.findIngredientMatches(eq(RecipeStatus.PUBLISHED), any())).thenReturn(List.of());

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                List.of(flour.getId(), flour.getId(), sugar.getId()), null);

        assertThat(response.selectedIngredients())
                .extracting(RecipeSuggestionResponse.SelectedIngredient::ingredientName)
                .containsExactly("Bột mì", "Đường");
        verify(ingredientRepository).findAllById(new LinkedHashSet<>(List.of(flour.getId(), sugar.getId())));
        assertThat(response.recipes()).isEmpty();
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING, NO_MATCH_WARNING);
        verify(recipeRepository, never()).findSuggestionRecipesWithIngredients(any(), any());
    }

    // UTCID04
    @Test
    void suggest_exactly20Ingredients_shouldBeAccepted() {
        givenCustomer();
        Ingredient[] twenty = IntStream.range(0, 20).mapToObj(i -> ingredient("Ingredient " + i)).toArray(Ingredient[]::new);
        givenSharedIngredients(twenty);
        when(recipeRepository.findIngredientMatches(eq(RecipeStatus.PUBLISHED), any())).thenReturn(List.of());

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(twenty), 5);

        assertThat(response.selectedIngredients()).hasSize(20);
    }

    // UTCID05
    @Test
    void suggest_nullEmptyNullIdOr21Ingredients_shouldThrowInvalidSelection() {
        List<UUID> twentyOne = IntStream.range(0, 21).mapToObj(i -> UUID.randomUUID()).toList();
        List<List<UUID>> invalidLists = Arrays.asList(null, List.of(), Arrays.asList(flour.getId(), null), twentyOne);

        for (List<UUID> ids : invalidLists) {
            assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(ids, null),
                    RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }
    }

    // UTCID06
    @Test
    void suggest_limitZeroOrSix_shouldThrowInvalidLimit() {
        for (int limit : new int[]{0, 6}) {
            assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(ids(flour), limit),
                    RecipeSuggestionErrorCode.INVALID_SUGGESTION_LIMIT);
        }
    }

    // UTCID07
    @Test
    void suggest_userWithoutCustomerProfile_shouldThrowProfileNotFound() {
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        assertAppException(() -> recipeSuggestionService.suggest(ids(flour), null),
                CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
        verifyNoInteractions(ingredientRepository, recipeRepository);
    }

    // UTCID08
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

    // UTCID09
    @Test
    void suggest_selectedAndMissingIngredientsWithMyAllergens_shouldWarnButKeepTheRecipe() {
        givenCustomer();
        givenSharedIngredients(butter, sugar);
        givenPublishedRecipes(recipe("Bánh quy bơ", flour, sugar, butter));
        givenAllergens(Map.of(flour.getId(), List.of(gluten), butter.getId(), List.of(dairy)),
                Set.of(gluten.id(), dairy.id()));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(ids(butter, sugar), null);

        // Selected Bơ has my allergen Sữa; Đường has none.
        RecipeSuggestionResponse.SelectedIngredient selectedButter = response.selectedIngredients().get(0);
        assertThat(selectedButter.allergens()).containsExactly(dairy);
        assertThat(selectedButter.myAllergenWarnings()).containsExactly(dairy);
        assertThat(response.selectedIngredients().get(1).allergens()).isEmpty();
        // The recipe is kept and warns about Gluten of the missing Bột mì too.
        RecipeSuggestionItem item = response.recipes().get(0);
        assertThat(item.title()).isEqualTo("Bánh quy bơ");
        assertThat(item.missingIngredients()).containsExactly("Bột mì");
        assertThat(item.allergens()).containsExactly(gluten, dairy);
        assertThat(item.myAllergenWarnings()).containsExactly(gluten, dairy);
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING,
                "Selected ingredient \"Bơ\" contains your allergens: Sữa.",
                "1 suggested recipe(s) contain your allergens; see myAllergenWarnings.");
    }

    // UTCID10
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

    // ---------- amounts (UTCID11+) ----------

    private static final String QUANTITY_WARNING = "Amounts are compared only between compatible units (g/kg, ml/l/spoons, "
            + "or the same count unit); grams and millilitres are not converted, so such amounts show as UNKNOWN_QUANTITY.";

    private final MeasurementUnit gram = unit("g");
    private final MeasurementUnit kilogram = unit("kg");
    private final MeasurementUnit millilitre = unit("ml");
    private final MeasurementUnit piece = unit("quả");

    private static MeasurementUnit unit(String name) {
        return MeasurementUnit.builder().id(UUID.randomUUID()).name(name).build();
    }

    private static RecipeIngredient line(Ingredient ingredient, String quantity, MeasurementUnit unit) {
        return RecipeIngredient.builder().ingredient(ingredient).quantity(new BigDecimal(quantity)).unit(unit).build();
    }

    private static Recipe recipe(String title, Integer servings, RecipeIngredient... lines) {
        return Recipe.builder().id(UUID.randomUUID()).title(title).servings(servings).ingredients(List.of(lines)).build();
    }

    private static IngredientAmount have(Ingredient ingredient, String quantity, MeasurementUnit unit) {
        return new IngredientAmount(ingredient.getId(), new BigDecimal(quantity), unit.getId());
    }

    private static IngredientAmount haveUnknown(Ingredient ingredient) {
        return new IngredientAmount(ingredient.getId(), null, null);
    }

    private static RecipeSuggestionRequest withAmounts(IngredientAmount... amounts) {
        return new RecipeSuggestionRequest(null, List.of(amounts), null);
    }

    private void givenUnits(MeasurementUnit... units) {
        when(unitRepository.findAllById(any())).thenReturn(List.of(units));
    }

    private static IngredientCheck checkOf(RecipeSuggestionItem item, Ingredient ingredient) {
        return item.ingredients().stream()
                .filter(check -> check.ingredientId().equals(ingredient.getId()))
                .findFirst().orElseThrow();
    }

    // UTCID11
    @Test
    void suggest_enoughOfEveryIngredient_shouldMarkEnoughAndComputeBatchRatioAndServings() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        givenUnits(kilogram, gram);
        givenPublishedRecipes(recipe("Bánh quy", 4, line(flour, "200", gram), line(sugar, "100", gram)));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                withAmounts(have(flour, "0.5", kilogram), have(sugar, "150", gram)));

        RecipeSuggestionItem item = response.recipes().getFirst();
        IngredientCheck flourCheck = checkOf(item, flour);
        assertThat(flourCheck.status()).isEqualTo(Status.ENOUGH);
        assertThat(flourCheck.requiredQuantity()).isEqualByComparingTo("200");
        assertThat(flourCheck.availableQuantity()).isEqualByComparingTo("500");
        assertThat(flourCheck.shortageQuantity()).isEqualByComparingTo("0");
        assertThat(flourCheck.unitName()).isEqualTo("g");
        assertThat(checkOf(item, sugar).status()).isEqualTo(Status.ENOUGH);
        assertThat(item.fulfillment()).isEqualTo(1.0);
        assertThat(item.batchRatio()).isEqualByComparingTo("1.5");
        assertThat(item.servings()).isEqualTo(4);
        assertThat(item.possibleServings()).isEqualByComparingTo("6");
        assertThat(response.warnings()).containsExactly(QUANTITY_WARNING);
    }

    // UTCID12
    @Test
    void suggest_notEnoughOfAnIngredient_shouldShowShortageAndRankTheRecipeLower() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        givenUnits(gram);
        Recipe bigCake = recipe("Bánh lớn", 8, line(flour, "1000", gram), line(sugar, "100", gram));
        Recipe smallCake = recipe("Bánh nhỏ", 2, line(flour, "200", gram), line(sugar, "100", gram));
        givenPublishedRecipes(bigCake, smallCake);

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                withAmounts(have(flour, "500", gram), have(sugar, "100", gram)));

        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title).containsExactly("Bánh nhỏ", "Bánh lớn");
        RecipeSuggestionItem big = response.recipes().get(1);
        IngredientCheck flourCheck = checkOf(big, flour);
        assertThat(flourCheck.status()).isEqualTo(Status.NOT_ENOUGH);
        assertThat(flourCheck.availableQuantity()).isEqualByComparingTo("500");
        assertThat(flourCheck.shortageQuantity()).isEqualByComparingTo("500");
        assertThat(big.fulfillment()).isEqualTo(0.75);
        assertThat(big.coverage()).isEqualTo(1.0);
        assertThat(big.batchRatio()).isEqualByComparingTo("0.5");
        assertThat(big.possibleServings()).isEqualByComparingTo("4");
        assertThat(response.warnings()).containsExactly(QUANTITY_WARNING,
                "1 suggested recipe(s) need more of an ingredient than you have; see ingredients with status NOT_ENOUGH.");
    }

    // UTCID13
    @Test
    void suggest_amountInIncompatibleUnitOrWithoutAmount_shouldBeUnknownQuantityAndEchoTheSentAmounts() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        givenUnits(millilitre);
        givenPublishedRecipes(recipe("Bánh quy", 4, line(flour, "200", gram), line(sugar, "100", gram)));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                withAmounts(have(flour, "300", millilitre), haveUnknown(sugar)));

        RecipeSuggestionItem item = response.recipes().getFirst();
        assertThat(item.ingredients()).extracting(IngredientCheck::status)
                .containsOnly(Status.UNKNOWN_QUANTITY);
        assertThat(checkOf(item, flour).requiredQuantity()).isEqualByComparingTo("200");
        assertThat(checkOf(item, flour).availableQuantity()).isNull();
        assertThat(item.fulfillment()).isEqualTo(1.0);
        assertThat(item.batchRatio()).isNull();
        assertThat(item.possibleServings()).isNull();
        // Selected ingredients echo what was sent: 300 ml of flour, no amount for sugar.
        RecipeSuggestionResponse.SelectedIngredient selectedFlour = response.selectedIngredients().get(0);
        assertThat(selectedFlour.quantity()).isEqualByComparingTo("300");
        assertThat(selectedFlour.unitId()).isEqualTo(millilitre.getId());
        assertThat(selectedFlour.unitName()).isEqualTo("ml");
        assertThat(response.selectedIngredients().get(1).quantity()).isNull();
        assertThat(response.selectedIngredients().get(1).unitName()).isNull();
    }

    // UTCID14
    @Test
    void suggest_recipeIngredientNotSelected_shouldBeMissingWithRequiredAmountAndScoreZero() {
        givenCustomer();
        givenSharedIngredients(egg);
        givenUnits(piece);
        givenPublishedRecipes(recipe("Bánh trứng", 2, line(egg, "4", piece), line(milk, "200", millilitre)));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(withAmounts(have(egg, "6", piece)));

        RecipeSuggestionItem item = response.recipes().getFirst();
        IngredientCheck milkCheck = checkOf(item, milk);
        assertThat(milkCheck.status()).isEqualTo(Status.MISSING);
        assertThat(milkCheck.requiredQuantity()).isEqualByComparingTo("200");
        assertThat(milkCheck.unitName()).isEqualTo("ml");
        assertThat(milkCheck.availableQuantity()).isNull();
        assertThat(checkOf(item, egg).status()).isEqualTo(Status.ENOUGH);
        assertThat(item.fulfillment()).isEqualTo(0.5);
        assertThat(item.missingIngredients()).containsExactly("Sữa tươi");
        // Enough eggs for 1.5 batches, but no milk: the recipe cannot be made, so no batch count.
        assertThat(item.batchRatio()).isNull();
        assertThat(item.possibleServings()).isNull();
    }

    // UTCID15
    @Test
    void suggest_ingredientOnSeveralRecipeLines_shouldAddUpTheRequiredAmount() {
        givenCustomer();
        givenSharedIngredients(butter);
        givenUnits(gram);
        givenPublishedRecipes(recipe("Bánh bơ", 1, line(butter, "200", gram), line(butter, "0.1", kilogram)));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(withAmounts(have(butter, "250", gram)));

        IngredientCheck butterCheck = checkOf(response.recipes().getFirst(), butter);
        assertThat(response.recipes().getFirst().ingredients()).hasSize(1);
        assertThat(butterCheck.status()).isEqualTo(Status.NOT_ENOUGH);
        assertThat(butterCheck.requiredQuantity()).isEqualByComparingTo("300");
        assertThat(butterCheck.shortageQuantity()).isEqualByComparingTo("50");
    }

    // UTCID16
    @Test
    void suggest_onlyIngredientIdsInRequest_shouldBehaveLikeBeforeAmounts() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        givenPublishedRecipes(recipe("Bánh quy bơ", flour, sugar, butter));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                new RecipeSuggestionRequest(ids(flour, sugar), null, null));

        RecipeSuggestionItem item = response.recipes().getFirst();
        assertThat(item.fulfillment()).isEqualTo(item.coverage());
        assertThat(checkOf(item, butter).status()).isEqualTo(Status.MISSING);
        assertThat(checkOf(item, flour).status()).isEqualTo(Status.UNKNOWN_QUANTITY);
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING);
        verifyNoInteractions(unitRepository);
    }

    // UTCID17
    @Test
    void suggest_bothListsOrSameIngredientTwiceWithAmounts_shouldReject() {
        RecipeSuggestionRequest bothLists = new RecipeSuggestionRequest(ids(flour),
                List.of(have(sugar, "100", gram)), null);
        RecipeSuggestionRequest sameIngredientTwice = withAmounts(have(flour, "100", gram), have(flour, "200", gram));

        for (RecipeSuggestionRequest request : List.of(bothLists, sameIngredientTwice)) {
            assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(request),
                    RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }
    }

    // UTCID18
    @Test
    void suggest_quantityWithoutUnitZeroOrTooLarge_shouldRejectAmount() {
        List<RecipeSuggestionRequest> invalidAmounts = List.of(
                withAmounts(new IngredientAmount(flour.getId(), new BigDecimal("100"), null)),
                withAmounts(have(flour, "0", gram)),
                withAmounts(have(flour, "100001", gram)));

        for (RecipeSuggestionRequest request : invalidAmounts) {
            assertRejectedBeforeQuerying(() -> recipeSuggestionService.suggest(request),
                    RecipeSuggestionErrorCode.INVALID_INGREDIENT_AMOUNT);
        }
    }

    // UTCID19
    @Test
    void suggest_unknownOrUnpublishedUnit_shouldRejectAmount() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        MeasurementUnit aiUnit = MeasurementUnit.builder().id(UUID.randomUUID()).name("bát")
                .status(CatalogStatus.AI_GENERATED).build();
        givenUnits(aiUnit);

        assertAppException(() -> recipeSuggestionService.suggest(
                        withAmounts(have(flour, "100", aiUnit), have(sugar, "1", unit("chén")))),
                RecipeSuggestionErrorCode.INVALID_INGREDIENT_AMOUNT);
        verifyNoInteractions(recipeRepository);
    }

    // UTCID20
    @Test
    void suggest_smallAmountsAcrossUnits_shouldScoreUnroundedAndNeverShowZeroShortage() {
        givenCustomer();
        givenSharedIngredients(flour, sugar);
        givenUnits(gram);
        givenPublishedRecipes(recipe("Bánh nhỏ", 2, line(flour, "0.5", kilogram), line(sugar, "0.01", kilogram)));

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                withAmounts(have(flour, "499.9", gram), have(sugar, "5", gram)));

        RecipeSuggestionItem item = response.recipes().getFirst();
        // 5 g = 0.005 kg: half of what is needed, even though 0.005 would round up to 0.01 at 2 decimals.
        IngredientCheck sugarCheck = checkOf(item, sugar);
        assertThat(sugarCheck.status()).isEqualTo(Status.NOT_ENOUGH);
        assertThat(sugarCheck.requiredQuantity()).isEqualByComparingTo("0.01");
        assertThat(sugarCheck.availableQuantity()).isEqualByComparingTo("0.005");
        assertThat(sugarCheck.shortageQuantity()).isEqualByComparingTo("0.005");
        // 499.9 g = 0.4999 kg: shown as 0.499 available and 0.001 short, never as "short 0".
        IngredientCheck flourCheck = checkOf(item, flour);
        assertThat(flourCheck.status()).isEqualTo(Status.NOT_ENOUGH);
        assertThat(flourCheck.availableQuantity()).isEqualByComparingTo("0.499");
        assertThat(flourCheck.shortageQuantity()).isEqualByComparingTo("0.001");
        assertThat(item.fulfillment()).isCloseTo((0.5 + 0.9998) / 2, within(1e-9));
        assertThat(item.batchRatio()).isEqualByComparingTo("0.5");
        assertThat(item.possibleServings()).isEqualByComparingTo("1");
    }

    // ---------- vegetarian (UTCID21+) ----------

    private static Ingredient tagged(String name, VegetarianStatus status) {
        return Ingredient.builder().id(UUID.randomUUID()).name(name).vegetarianStatus(status).build();
    }

    private final Ingredient vegFlour = tagged("Bột mì", VegetarianStatus.VEGETARIAN);
    private final Ingredient vegEgg = tagged("Trứng gà", VegetarianStatus.VEGETARIAN);
    private final Ingredient vegMilk = tagged("Sữa tươi", VegetarianStatus.VEGETARIAN);
    private final Ingredient gelatin = tagged("Gelatin", VegetarianStatus.NON_VEGETARIAN);
    private final Ingredient untaggedVanilla = tagged("Vani", VegetarianStatus.UNKNOWN);

    // UTCID21
    @Test
    void suggest_vegetarianOnlyTrue_shouldKeepOnlyAllVegetarianRecipesAndWarnAboutNonVegetarianSelection() {
        givenCustomer();
        givenSharedIngredients(vegFlour, vegEgg, gelatin);
        Recipe custard = recipe("Bánh flan", vegEgg, vegMilk);
        Recipe pannaCotta = recipe("Panna cotta", vegMilk, gelatin);
        Recipe vanillaCake = recipe("Bánh bông lan vani", vegFlour, vegEgg, untaggedVanilla);
        // A line whose catalog ingredient is missing cannot be checked either.
        Recipe broken = Recipe.builder().id(UUID.randomUUID()).title("Bánh lỗi").ingredients(List.of(
                RecipeIngredient.builder().ingredient(vegEgg).build(), RecipeIngredient.builder().build())).build();
        givenPublishedRecipes(custard, pannaCotta, vanillaCake, broken);

        RecipeSuggestionResponse response = recipeSuggestionService.suggest(
                new RecipeSuggestionRequest(ids(vegFlour, vegEgg, gelatin), null, 5, true));

        // Gelatin makes Panna cotta NON_VEGETARIAN; untagged Vani and the missing ingredient leave the others UNKNOWN.
        assertThat(response.vegetarianOnly()).isTrue();
        assertThat(response.recipes()).extracting(RecipeSuggestionItem::title).containsExactly("Bánh flan");
        assertThat(response.recipes().get(0).vegetarianStatus()).isEqualTo(VegetarianStatus.VEGETARIAN);
        assertThat(response.selectedIngredients()).extracting(RecipeSuggestionResponse.SelectedIngredient::vegetarianStatus)
                .containsExactly(VegetarianStatus.VEGETARIAN, VegetarianStatus.VEGETARIAN, VegetarianStatus.NON_VEGETARIAN);
        assertThat(response.warnings()).containsExactly(COVERAGE_WARNING,
                "Selected ingredient \"Gelatin\" is not vegetarian; vegetarian recipes never use it, so it is never matched.");
    }

    // UTCID22
    @Test
    void suggest_vegetarianOnlyNotSent_shouldFollowTheDietAndFalseShouldShowEveryRecipe() {
        Customer vegetarian = new Customer();
        vegetarian.setDietPreference(DietPreference.LACTO_OVO_VEGETARIAN);
        when(customerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(vegetarian));
        givenSharedIngredients(vegMilk);
        givenPublishedRecipes(recipe("Panna cotta", vegMilk, gelatin), recipe("Bánh bông lan vani", vegFlour, untaggedVanilla));

        // Not sent: the vegetarian diet applies and no recipe is left.
        RecipeSuggestionResponse byDiet = recipeSuggestionService.suggest(
                new RecipeSuggestionRequest(ids(vegMilk), null, null, null));
        assertThat(byDiet.vegetarianOnly()).isTrue();
        assertThat(byDiet.recipes()).isEmpty();
        assertThat(byDiet.warnings()).containsExactly(COVERAGE_WARNING,
                "No published vegetarian recipe matched this selection.");

        // The older form (ids only, no request) follows the diet too.
        assertThat(recipeSuggestionService.suggest(ids(vegMilk), null).vegetarianOnly()).isTrue();

        // Amounts form with true: same filter.
        RecipeSuggestionResponse withAmounts = recipeSuggestionService.suggest(new RecipeSuggestionRequest(
                null, List.of(haveUnknown(vegMilk)), null, true));
        assertThat(withAmounts.vegetarianOnly()).isTrue();
        assertThat(withAmounts.recipes()).isEmpty();

        // false: every recipe, each with its status.
        RecipeSuggestionResponse everything = recipeSuggestionService.suggest(
                new RecipeSuggestionRequest(ids(vegMilk), null, null, false));
        assertThat(everything.vegetarianOnly()).isFalse();
        assertThat(everything.recipes()).extracting(RecipeSuggestionItem::title, RecipeSuggestionItem::vegetarianStatus)
                .containsExactly(tuple("Panna cotta", VegetarianStatus.NON_VEGETARIAN));
    }
}
