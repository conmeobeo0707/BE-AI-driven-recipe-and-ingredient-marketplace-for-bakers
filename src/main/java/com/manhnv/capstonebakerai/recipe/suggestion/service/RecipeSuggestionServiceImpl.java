package com.manhnv.capstonebakerai.recipe.suggestion.service;

import com.manhnv.capstonebakerai.allergen.dto.AllergenResponse;
import com.manhnv.capstonebakerai.allergen.service.AllergenWarningHelper;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.suggestion.dto.RecipeSuggestionResponse;
import com.manhnv.capstonebakerai.recipe.suggestion.dto.RecipeSuggestionItem;
import com.manhnv.capstonebakerai.recipe.suggestion.exception.RecipeSuggestionErrorCode;
import com.manhnv.capstonebakerai.recipe.suggestion.repository.RecipeIngredientMatch;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecipeSuggestionServiceImpl implements RecipeSuggestionService {

    private static final int DEFAULT_LIMIT = 3;
    private static final int MAX_LIMIT = 5;

    private final CustomerRepository customerRepository;
    private final IngredientRepository ingredientRepository;
    private final RecipeRepository recipeRepository;
    private final AllergenWarningHelper allergenWarningHelper;

    // A recipe picked for the answer, with its catalog ingredient IDs (to look up allergens afterwards).
    private record Candidate(RecipeSuggestionItem item, Set<UUID> ingredientIds) {
    }

    @Override
    public RecipeSuggestionResponse suggest(List<UUID> ingredientIds, Integer requestedLimit) {
        if (ingredientIds == null || ingredientIds.isEmpty()
                || ingredientIds.size() > 20
                || ingredientIds.stream().anyMatch(Objects::isNull)) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }
        int limit = validateLimit(requestedLimit);
        Customer customer = requireCustomer();

        Set<UUID> ids = new LinkedHashSet<>(ingredientIds);
        Map<UUID, Ingredient> selected = ingredientRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Ingredient::getId, ingredient -> ingredient));
        if (selected.size() != ids.size()) {
            throw new AppException(RecipeSuggestionErrorCode.INVALID_INGREDIENT_SELECTION);
        }

        List<Candidate> candidates = findRecipes(ids, limit);

        // One allergen query for the selected ingredients and every ingredient of the suggested recipes.
        Set<UUID> allIngredientIds = new HashSet<>(ids);
        candidates.forEach(candidate -> allIngredientIds.addAll(candidate.ingredientIds()));
        Map<UUID, List<AllergenResponse>> allergensByIngredient = allergenWarningHelper.byIngredient(allIngredientIds);
        Set<UUID> myAllergenIds = allergenWarningHelper.customerAllergenIds(customer.getId());

        List<String> warnings = new ArrayList<>();
        warnings.add("Coverage compares ingredient types only; quantities are not checked.");
        List<RecipeSuggestionResponse.SelectedIngredient> selectedIngredients = new ArrayList<>();
        for (UUID id : ids) {
            List<AllergenResponse> allergens = AllergenWarningHelper.union(List.of(id), allergensByIngredient);
            List<AllergenResponse> mine = AllergenWarningHelper.mine(allergens, myAllergenIds);
            String name = selected.get(id).getName();
            if (!mine.isEmpty()) {
                warnings.add("Selected ingredient \"" + name + "\" contains your allergens: "
                        + AllergenWarningHelper.names(mine) + ".");
            }
            selectedIngredients.add(new RecipeSuggestionResponse.SelectedIngredient(id, name, allergens, mine));
        }
        List<RecipeSuggestionItem> recipes = candidates.stream()
                .map(candidate -> withAllergens(candidate, allergensByIngredient, myAllergenIds))
                .toList();
        long withMyAllergens = recipes.stream().filter(recipe -> !recipe.myAllergenWarnings().isEmpty()).count();
        if (withMyAllergens > 0) {
            warnings.add(withMyAllergens + " suggested recipe(s) contain your allergens; see myAllergenWarnings.");
        }
        if (recipes.isEmpty()) {
            warnings.add("No published recipe matched this selection.");
        }
        return new RecipeSuggestionResponse(selectedIngredients, recipes, warnings);
    }

    private static RecipeSuggestionItem withAllergens(Candidate candidate, Map<UUID, List<AllergenResponse>> allergensByIngredient,
                                                      Set<UUID> myAllergenIds) {
        RecipeSuggestionItem item = candidate.item();
        List<AllergenResponse> allergens = AllergenWarningHelper.union(candidate.ingredientIds(), allergensByIngredient);
        return new RecipeSuggestionItem(item.recipeId(), item.title(), item.matchedIngredientCount(),
                item.totalIngredientCount(), item.coverage(), item.matchedIngredients(), item.missingIngredients(),
                allergens, AllergenWarningHelper.mine(allergens, myAllergenIds));
    }

    private List<Candidate> findRecipes(Set<UUID> ids, int limit) {
        Set<UUID> recipeIds = recipeRepository.findIngredientMatches(RecipeStatus.PUBLISHED, ids).stream()
                .map(RecipeIngredientMatch::getRecipeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (recipeIds.isEmpty()) {
            return List.of();
        }
        return recipeRepository.findSuggestionRecipesWithIngredients(recipeIds, RecipeStatus.PUBLISHED).stream()
                .filter(recipe -> recipe.getIngredients() != null && !recipe.getIngredients().isEmpty())
                .map(recipe -> toSuggestion(recipe, ids))
                .filter(candidate -> candidate.item().matchedIngredientCount() > 0)
                .sorted(Comparator.comparing(Candidate::item, Comparator.comparingDouble(RecipeSuggestionItem::coverage).reversed()
                        .thenComparing(RecipeSuggestionItem::matchedIngredientCount, Comparator.reverseOrder())
                        .thenComparing(RecipeSuggestionItem::title, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(RecipeSuggestionItem::recipeId)))
                .limit(limit).toList();
    }

    private Candidate toSuggestion(Recipe recipe, Set<UUID> inputIngredientIds) {
        Map<UUID, Ingredient> ingredients = new LinkedHashMap<>();
        for (RecipeIngredient recipeIngredient : recipe.getIngredients()) {
            Ingredient ingredient = recipeIngredient.getIngredient();
            if (ingredient != null) {
                ingredients.putIfAbsent(ingredient.getId(), ingredient);
            }
        }
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (Ingredient ingredient : ingredients.values()) {
            (inputIngredientIds.contains(ingredient.getId()) ? matched : missing).add(ingredient.getName());
        }
        matched.sort(String.CASE_INSENSITIVE_ORDER);
        missing.sort(String.CASE_INSENSITIVE_ORDER);
        int total = ingredients.size();
        //coverage = matched / total
        return new Candidate(new RecipeSuggestionItem(recipe.getId(), recipe.getTitle(), matched.size(), total,
                total == 0 ? 0 : (double) matched.size() / total, matched, missing, List.of(), List.of()),
                ingredients.keySet());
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
