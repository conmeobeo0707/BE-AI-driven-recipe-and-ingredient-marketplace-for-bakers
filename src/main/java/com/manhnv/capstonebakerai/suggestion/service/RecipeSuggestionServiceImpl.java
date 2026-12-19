package com.manhnv.capstonebakerai.suggestion.service;

import com.manhnv.capstonebakerai.catalog.enums.VegetarianStatus;
import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenWarningHelper;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.helper.VietnameseOrder;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientMatch;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionItem;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionItem.IngredientCheck;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionItem.Status;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionRequest;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionRequest.IngredientAmount;
import com.manhnv.capstonebakerai.suggestion.dto.RecipeSuggestionResponse;
import com.manhnv.capstonebakerai.suggestion.exception.RecipeSuggestionErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecipeSuggestionServiceImpl implements RecipeSuggestionService {

    private static final int DEFAULT_LIMIT = 3;
    private static final int MAX_LIMIT = 5;
    private static final int MAX_INGREDIENTS = 20;
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("100000");

    static final String COVERAGE_WARNING = "Coverage compares ingredient types only; quantities are not checked.";
    static final String QUANTITY_WARNING = "Amounts are compared only between compatible units (g/kg, ml/l/spoons, "
            + "or the same count unit); grams and millilitres are not converted, so such amounts show as UNKNOWN_QUANTITY.";
    // Score of an ingredient whose amount was sent in a unit that cannot be compared with the recipe's
    // (2 eggs needed, "1 g" sent): counted as "has some" rather than "has enough", so a wrong unit does not
    // rank a recipe above the same amount sent in the right unit.
    static final double UNCOMPARABLE_UNIT_SCORE = 0.5;

    private final CustomerRepository customerRepository;
    private final IngredientRepository ingredientRepository;
    private final RecipeRepository recipeRepository;
    private final AllergenWarningHelper allergenWarningHelper;
    private final MeasurementUnitRepository unitRepository;
    private final UnitConverter unitConverter;

    // A recipe picked for the answer, with its catalog ingredient IDs (to look up allergens afterwards).
    private record Candidate(RecipeSuggestionItem item, Set<UUID> ingredientIds) {
    }

    // What the customer has of one ingredient; quantity and unit are null when no amount was sent.
    private record Available(BigDecimal quantity, MeasurementUnit unit) {
    }

    // Total a recipe needs of one ingredient, in the unit of its first line.
    private record Required(BigDecimal quantity, MeasurementUnit unit) {
    }

    @Override
    public RecipeSuggestionResponse suggest(List<UUID> ingredientIds, Integer requestedLimit) {
        return suggestAmounts(withoutAmounts(ingredientIds), requestedLimit, null);
    }

    private static List<IngredientAmount> withoutAmounts(List<UUID> ingredientIds) {
        if (ingredientIds == null || ingredientIds.isEmpty()
                || ingredientIds.size() > MAX_INGREDIENTS
                || ingredientIds.stream().anyMatch(Objects::isNull)) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }
        // Duplicate IDs are merged, as before amounts existed.
        return new LinkedHashSet<>(ingredientIds).stream()
                .map(id -> new IngredientAmount(id, null, null))
                .toList();
    }

    @Override
    public RecipeSuggestionResponse suggest(RecipeSuggestionRequest request) {
        List<IngredientAmount> amounts = request.ingredients();
        boolean hasIds = request.ingredientIds() != null && !request.ingredientIds().isEmpty();
        boolean hasAmounts = amounts != null && !amounts.isEmpty();
        if (hasIds && hasAmounts) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION,
                    "Send either ingredientIds or ingredients, not both");
        }
        if (!hasAmounts) {
            return suggestAmounts(withoutAmounts(request.ingredientIds()), request.limit(), request.vegetarianOnly());
        }
        if (amounts.size() > MAX_INGREDIENTS
                || amounts.stream().anyMatch(amount -> amount == null || amount.ingredientId() == null)) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }
        // With amounts a duplicate is ambiguous (which amount?), so it is rejected instead of merged.
        if (amounts.stream().map(IngredientAmount::ingredientId).distinct().count() != amounts.size()) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION,
                    "Each ingredient can appear only once");
        }
        for (IngredientAmount amount : amounts) {
            if ((amount.quantity() == null) != (amount.unitId() == null)
                    || (amount.quantity() != null && (amount.quantity().signum() <= 0
                    || amount.quantity().compareTo(MAX_QUANTITY) > 0))) {
                throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_AMOUNT);
            }
        }
        return suggestAmounts(amounts, request.limit(), request.vegetarianOnly());
    }

    private RecipeSuggestionResponse suggestAmounts(List<IngredientAmount> amounts, Integer requestedLimit,
                                                    Boolean requestedVegetarianOnly) {
        int limit = validateLimit(requestedLimit);
        Customer customer = requireCustomer();
        // Not sent: follow the diet the customer saved in their profile.
        boolean vegetarianOnly = requestedVegetarianOnly != null ? requestedVegetarianOnly : customer.isVegetarian();

        Set<UUID> ids = amounts.stream().map(IngredientAmount::ingredientId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, Ingredient> selected = ingredientRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Ingredient::getId, ingredient -> ingredient));
        if (selected.size() != ids.size()) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }
        Map<UUID, Available> available = available(amounts);
        boolean anyAmount = available.values().stream().anyMatch(have -> have.quantity() != null);

        List<Candidate> candidates = findRecipes(available, limit, vegetarianOnly);

        // One allergen query for the selected ingredients and every ingredient of the suggested recipes.
        Set<UUID> allIngredientIds = new HashSet<>(ids);
        candidates.forEach(candidate -> allIngredientIds.addAll(candidate.ingredientIds()));
        Map<UUID, List<AllergenResponse>> allergensByIngredient = allergenWarningHelper.byIngredient(allIngredientIds);
        Set<UUID> myAllergenIds = allergenWarningHelper.customerAllergenIds(customer.getId());

        List<String> warnings = new ArrayList<>();
        warnings.add(anyAmount ? QUANTITY_WARNING : COVERAGE_WARNING);
        List<RecipeSuggestionResponse.SelectedIngredient> selectedIngredients = new ArrayList<>();
        for (UUID id : ids) {
            List<AllergenResponse> allergens = AllergenWarningHelper.union(List.of(id), allergensByIngredient);
            List<AllergenResponse> mine = AllergenWarningHelper.mine(allergens, myAllergenIds);
            String name = selected.get(id).getName();
            if (!mine.isEmpty()) {
                warnings.add("Selected ingredient \"" + name + "\" contains your allergens: "
                        + AllergenWarningHelper.names(mine) + ".");
            }
            VegetarianStatus vegetarianStatus = vegetarianStatus(selected.get(id));
            if (vegetarianOnly && vegetarianStatus == VegetarianStatus.NON_VEGETARIAN) {
                warnings.add("Selected ingredient \"" + name + "\" is not vegetarian; "
                        + "vegetarian recipes never use it, so it is never matched.");
            }
            Available have = available.get(id);
            selectedIngredients.add(new RecipeSuggestionResponse.SelectedIngredient(id, name, allergens, mine,
                    have.quantity(),
                    have.unit() == null ? null : have.unit().getId(),
                    have.unit() == null ? null : have.unit().getName(),
                    vegetarianStatus));
        }
        List<RecipeSuggestionItem> recipes = candidates.stream()
                .map(candidate -> withAllergens(candidate, allergensByIngredient, myAllergenIds))
                .toList();
        long withMyAllergens = recipes.stream().filter(recipe -> !recipe.myAllergenWarnings().isEmpty()).count();
        if (withMyAllergens > 0) {
            warnings.add(withMyAllergens + " suggested recipe(s) contain your allergens; see myAllergenWarnings.");
        }
        long notEnough = recipes.stream()
                .filter(recipe -> recipe.ingredients().stream().anyMatch(check -> check.status() == Status.NOT_ENOUGH))
                .count();
        if (notEnough > 0) {
            warnings.add(notEnough + " suggested recipe(s) need more of an ingredient than you have; "
                    + "see ingredients with status NOT_ENOUGH.");
        }
        if (recipes.isEmpty()) {
            warnings.add(vegetarianOnly ? "No published vegetarian recipe matched this selection."
                    : "No published recipe matched this selection.");
        }
        return new RecipeSuggestionResponse(selectedIngredients, recipes, warnings, vegetarianOnly);
    }

    // Loads the units of the amounts; every unit must exist and be published.
    private Map<UUID, Available> available(List<IngredientAmount> amounts) {
        Set<UUID> unitIds = amounts.stream().map(IngredientAmount::unitId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, MeasurementUnit> units = unitIds.isEmpty() ? Map.of()
                : unitRepository.findAllById(unitIds).stream()
                .filter(unit -> unit.getStatus() == CatalogStatus.PUBLISHED)
                .collect(Collectors.toMap(MeasurementUnit::getId, unit -> unit));
        if (units.size() != unitIds.size()) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_AMOUNT);
        }
        Map<UUID, Available> available = new LinkedHashMap<>();
        for (IngredientAmount amount : amounts) {
            available.put(amount.ingredientId(), new Available(amount.quantity(),
                    amount.unitId() == null ? null : units.get(amount.unitId())));
        }
        return available;
    }

    private static RecipeSuggestionItem withAllergens(Candidate candidate, Map<UUID, List<AllergenResponse>> allergensByIngredient,
                                                      Set<UUID> myAllergenIds) {
        RecipeSuggestionItem item = candidate.item();
        List<AllergenResponse> allergens = AllergenWarningHelper.union(candidate.ingredientIds(), allergensByIngredient);
        return new RecipeSuggestionItem(item.recipeId(), item.title(), item.matchedIngredientCount(),
                item.totalIngredientCount(), item.coverage(), item.matchedIngredients(), item.missingIngredients(),
                allergens, AllergenWarningHelper.mine(allergens, myAllergenIds), item.fulfillment(),
                item.batchRatio(), item.servings(), item.possibleServings(), item.ingredients(),
                item.vegetarianStatus());
    }

    // In vegetarian mode only recipes whose ingredients are all tagged VEGETARIAN are kept, before the limit,
    // so the answer has fewer recipes rather than non-vegetarian ones.
    private List<Candidate> findRecipes(Map<UUID, Available> available, int limit, boolean vegetarianOnly) {
        Set<UUID> recipeIds = recipeRepository.findIngredientMatches(RecipeStatus.PUBLISHED, available.keySet()).stream()
                .map(RecipeIngredientMatch::getRecipeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (recipeIds.isEmpty()) {
            return List.of();
        }
        // Without amounts fulfillment equals coverage, so the order is the same as before amounts existed.
        return recipeRepository.findSuggestionRecipesWithIngredients(recipeIds, RecipeStatus.PUBLISHED).stream()
                .filter(recipe -> recipe.getIngredients() != null && !recipe.getIngredients().isEmpty())
                .filter(recipe -> !vegetarianOnly || vegetarianStatus(recipe) == VegetarianStatus.VEGETARIAN)
                .map(recipe -> toSuggestion(recipe, available))
                .filter(candidate -> candidate.item().matchedIngredientCount() > 0)
                .sorted(Comparator.comparing(Candidate::item, Comparator.comparingDouble(RecipeSuggestionItem::fulfillment).reversed()
                        .thenComparing(Comparator.comparingDouble(RecipeSuggestionItem::coverage).reversed())
                        .thenComparing(RecipeSuggestionItem::matchedIngredientCount, Comparator.reverseOrder())
                        .thenComparing(RecipeSuggestionItem::title, Comparator.nullsLast(VietnameseOrder.NAME))
                        .thenComparing(RecipeSuggestionItem::recipeId)))
                .limit(limit).toList();
    }

    private Candidate toSuggestion(Recipe recipe, Map<UUID, Available> available) {
        // A recipe can list one ingredient on several lines (dough and filling): their amounts are added up.
        Map<UUID, List<RecipeIngredient>> linesByIngredient = new LinkedHashMap<>();
        Map<UUID, Ingredient> ingredients = new LinkedHashMap<>();
        for (RecipeIngredient line : recipe.getIngredients()) {
            Ingredient ingredient = line.getIngredient();
            if (ingredient != null) {
                ingredients.putIfAbsent(ingredient.getId(), ingredient);
                linesByIngredient.computeIfAbsent(ingredient.getId(), id -> new ArrayList<>()).add(line);
            }
        }
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        List<IngredientCheck> checks = new ArrayList<>();
        double scoreSum = 0;
        // Smallest have/need over the ingredients whose amounts could be compared, unrounded.
        BigDecimal lowestRatio = null;
        for (Ingredient ingredient : ingredients.values()) {
            Available have = available.get(ingredient.getId());
            (have != null ? matched : missing).add(ingredient.getName());
            Required need = required(linesByIngredient.get(ingredient.getId()));
            Checked checked = check(ingredient, need, have);
            checks.add(checked.check());
            scoreSum += checked.score();
            if (checked.ratio() != null) {
                lowestRatio = lowestRatio == null ? checked.ratio() : lowestRatio.min(checked.ratio());
            }
        }
        matched.sort(VietnameseOrder.NAME);
        missing.sort(VietnameseOrder.NAME);
        checks.sort(Comparator.comparing(IngredientCheck::ingredientName, Comparator.nullsLast(VietnameseOrder.NAME)));
        int total = ingredients.size();
        if (!missing.isEmpty()) {
            // The recipe cannot be made at all until the missing ingredients are bought: no batch count.
            lowestRatio = null;
        }
        BigDecimal batchRatio = lowestRatio == null ? null : plainDown(lowestRatio, 2);
        Integer servings = recipe.getServings();
        BigDecimal possibleServings = servings == null || lowestRatio == null ? null
                : plainDown(lowestRatio.multiply(BigDecimal.valueOf(servings)), 1);
        //coverage = matched / total
        return new Candidate(new RecipeSuggestionItem(recipe.getId(), recipe.getTitle(), matched.size(), total,
                total == 0 ? 0 : (double) matched.size() / total, matched, missing, List.of(), List.of(),
                total == 0 ? 0 : scoreSum / total, batchRatio, servings, possibleServings, checks,
                vegetarianStatus(recipe)),
                ingredients.keySet());
    }

    private static VegetarianStatus vegetarianStatus(Ingredient ingredient) {
        return ingredient.getVegetarianStatus() == null ? VegetarianStatus.UNKNOWN : ingredient.getVegetarianStatus();
    }

    private static VegetarianStatus vegetarianStatus(Recipe recipe) {
        return VegetarianStatus.ofRecipe(recipe.getIngredients().stream()
                .map(RecipeIngredient::getIngredient)
                .map(ingredient -> ingredient == null ? VegetarianStatus.UNKNOWN : vegetarianStatus(ingredient))
                .toList());
    }

    // The check shown to the customer, plus have/need unrounded (null unless both amounts are known),
    // so scores and batch counts are not skewed by the rounding of the displayed amounts, and the
    // ingredient's score in fulfillment: enough 1, not enough have/need, missing 0, unknown amount 1
    // (or UNCOMPARABLE_UNIT_SCORE when the customer sent an amount in a unit that cannot be compared).
    private record Checked(IngredientCheck check, BigDecimal ratio, double score) {
    }

    private Checked check(Ingredient ingredient, Required need, Available have) {
        BigDecimal required = need == null ? null : display(need.quantity(), RoundingMode.HALF_UP);
        UUID unitId = need == null ? null : need.unit().getId();
        String unitName = need == null ? null : need.unit().getName();
        if (have == null) {
            return new Checked(new IngredientCheck(ingredient.getId(), ingredient.getName(), Status.MISSING,
                    required, null, null, unitId, unitName), null, 0);
        }
        Optional<BigDecimal> converted = need == null || have.quantity() == null
                ? Optional.empty()
                : unitConverter.convert(have.quantity(), have.unit(), need.unit());
        if (converted.isEmpty()) {
            // Not sent, or the recipe has no amount: nothing to hold against the customer.
            boolean uncomparableUnit = need != null && have.quantity() != null;
            return new Checked(new IngredientCheck(ingredient.getId(), ingredient.getName(), Status.UNKNOWN_QUANTITY,
                    required, null, null, unitId, unitName), null, uncomparableUnit ? UNCOMPARABLE_UNIT_SCORE : 1);
        }
        BigDecimal haveInRecipeUnit = converted.get();
        BigDecimal ratio = haveInRecipeUnit.divide(need.quantity(), MathContext.DECIMAL64);
        if (haveInRecipeUnit.compareTo(need.quantity()) >= 0) {
            return new Checked(new IngredientCheck(ingredient.getId(), ingredient.getName(), Status.ENOUGH,
                    required, display(haveInRecipeUnit, RoundingMode.HALF_UP), BigDecimal.ZERO, unitId, unitName),
                    ratio, 1);
        }
        // Rounded so the shown numbers never claim more than the customer has or less than is missing.
        return new Checked(new IngredientCheck(ingredient.getId(), ingredient.getName(), Status.NOT_ENOUGH,
                required, display(haveInRecipeUnit, RoundingMode.DOWN),
                display(need.quantity().subtract(haveInRecipeUnit), RoundingMode.UP), unitId, unitName),
                ratio, ratio.doubleValue());
    }

    // Sum of the recipe's lines for one ingredient, or null when a line has no amount or the units cannot be added.
    private Required required(List<RecipeIngredient> lines) {
        MeasurementUnit unit = null;
        BigDecimal total = BigDecimal.ZERO;
        for (RecipeIngredient line : lines) {
            if (line.getQuantity() == null || line.getQuantity().signum() <= 0 || line.getUnit() == null) {
                return null;
            }
            if (unit == null) {
                unit = line.getUnit();
            }
            Optional<BigDecimal> converted = unitConverter.convert(line.getQuantity(), line.getUnit(), unit);
            if (converted.isEmpty()) {
                return null;
            }
            total = total.add(converted.get());
        }
        return unit == null ? null : new Required(total, unit);
    }

    // Amounts are shown with at most 3 decimals: enough for grams written in kg (5 g = 0.005 kg).
    private static BigDecimal display(BigDecimal value, RoundingMode roundingMode) {
        BigDecimal rounded = value.setScale(3, roundingMode);
        return rounded.signum() == 0 ? BigDecimal.ZERO : UnitConverter.plain(rounded);
    }

    private static BigDecimal plainDown(BigDecimal value, int scale) {
        BigDecimal rounded = value.setScale(scale, RoundingMode.DOWN);
        return rounded.signum() == 0 ? BigDecimal.ZERO : UnitConverter.plain(rounded);
    }

    private Customer requireCustomer() {
        return customerRepository.findByUser_UserId(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new AppException(CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND));
    }

    private int validateLimit(Integer requestedLimit) {
        if (requestedLimit != null && (requestedLimit < 1 || requestedLimit > MAX_LIMIT)) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_SUGGESTION_LIMIT);
        }
        return requestedLimit == null ? DEFAULT_LIMIT : requestedLimit;
    }
}
