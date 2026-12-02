package com.manhnv.capstonebakerai.recipe.pdf;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStepTool;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class RecipePdfDataLoader {

    static final int MAX_IMAGES_PER_STEP = 3;
    static final int MAX_STEP_IMAGES = 30;

    private static final Set<String> RECIPE_MANAGER_ROLES =
            Set.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_BAKER_STAFF");

    private final RecipeRepository recipeRepository;

    @Transactional(readOnly = true)
    public RecipePdfModel load(UUID recipeId) {
        Recipe recipe = recipeRepository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        ensureCanExport(recipe);
        return toModel(recipe);
    }

    static void ensureCanExport(Recipe recipe) {
        RecipeStatus status = recipe.getRecipeStatus();
        if (status == RecipeStatus.PUBLISHED) {
            return;
        }
        boolean allowed = status == RecipeStatus.PERSONAL ? isOwner(recipe) : hasAnyRole(RECIPE_MANAGER_ROLES);
        if (!allowed) {
            throw new AppException(RecipeErrorCode.RECIPE_NOT_FOUND);
        }
    }

    static RecipePdfModel toModel(Recipe recipe) {
        List<RecipeStep> steps = nullToEmpty(recipe.getSteps()).stream()
                .sorted(Comparator.comparing(RecipeStep::getStepNumber, Comparator.nullsLast(Integer::compareTo)))
                .toList();
        StepImageBudget budget = new StepImageBudget(MAX_STEP_IMAGES);
        List<RecipePdfStep> preparation = new ArrayList<>();
        List<RecipePdfStep> cooking = new ArrayList<>();
        for (RecipeStep step : steps) {
            RecipePdfStep pdfStep = toStep(step, budget);
            if (step.getRecipeStepType() == RecipeStepType.PREPARATION) {
                preparation.add(pdfStep);
            } else {
                cooking.add(pdfStep);
            }
        }
        List<RecipePdfStepGroup> groups = new ArrayList<>();
        if (!preparation.isEmpty()) {
            groups.add(new RecipePdfStepGroup("Chuẩn bị", preparation));
        }
        if (!cooking.isEmpty()) {
            groups.add(new RecipePdfStepGroup(preparation.isEmpty() ? "Các bước thực hiện" : "Thực hiện", cooking));
        }

        return new RecipePdfModel(
                recipe.getTitle(),
                subtitle(recipe),
                blankToNull(recipe.getDescription()),
                coverImageUrl(recipe),
                facts(recipe),
                nullToEmpty(recipe.getIngredients()).stream().map(RecipePdfDataLoader::toItem).toList(),
                nullToEmpty(recipe.getTools()).stream().map(RecipePdfDataLoader::toItem).toList(),
                groups);
    }

    private static String subtitle(Recipe recipe) {
        String category = recipe.getRecipeCategory() == null ? null : blankToNull(recipe.getRecipeCategory().getName());
        User author = recipe.getUser();
        String authorName = author == null ? null : blankToNull(author.getFullName());
        return blankToNull(Stream.of(category, authorName == null ? null : "Tác giả: " + authorName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" · ")));
    }

    private static List<RecipePdfFact> facts(Recipe recipe) {
        List<RecipePdfFact> facts = new ArrayList<>();
        addFact(facts, "Chuẩn bị", RecipePdfFormatter.duration(recipe.getPrepTimeMinutes()));
        addFact(facts, "Nấu / nướng", RecipePdfFormatter.duration(recipe.getCookTimeMinutes()));
        addFact(facts, "Tổng thời gian", RecipePdfFormatter.duration(
                RecipePdfFormatter.totalMinutes(recipe.getPrepTimeMinutes(), recipe.getCookTimeMinutes())));
        addFact(facts, "Khẩu phần", recipe.getServings() == null ? null : recipe.getServings() + " người");
        addFact(facts, "Độ khó", RecipePdfFormatter.difficulty(recipe.getDifficulty()));
        addFact(facts, "Đánh giá", RecipePdfFormatter.rating(recipe.getAverageRating(), recipe.getRatingCount()));
        return facts;
    }

    private static void addFact(List<RecipePdfFact> facts, String label, String value) {
        if (value != null) {
            facts.add(new RecipePdfFact(label, value));
        }
    }

    private static RecipePdfItem toItem(RecipeIngredient item) {
        String unit = item.getUnit() == null ? null : item.getUnit().getName();
        return new RecipePdfItem(item.getIngredient().getName(),
                RecipePdfFormatter.amount(item.getQuantity(), unit), blankToNull(item.getNote()));
    }

    private static RecipePdfItem toItem(RecipeTool item) {
        return new RecipePdfItem(item.getTool().getName(),
                RecipePdfFormatter.number(item.getQuantity()), blankToNull(item.getNote()));
    }

    private static RecipePdfStep toStep(RecipeStep step, StepImageBudget budget) {
        List<String> images = nullToEmpty(step.getImages()).stream()
                .sorted(Comparator.comparing(RecipeStepImage::getSortOrder, Comparator.nullsLast(Integer::compareTo)))
                .map(RecipeStepImage::getMedia)
                .map(RecipePdfDataLoader::imageUrl)
                .filter(Objects::nonNull)
                .limit(MAX_IMAGES_PER_STEP)
                .toList();
        return new RecipePdfStep(
                step.getStepNumber() == null ? 0 : step.getStepNumber(),
                blankToNull(step.getInstruction()),
                RecipePdfFormatter.duration(step.getDurationMinutes()),
                blankToNull(step.getNotes()),
                joinUsages(step.getIngredients(), RecipePdfDataLoader::stepIngredientText),
                joinUsages(step.getTools(), RecipePdfDataLoader::stepToolText),
                budget.take(images));
    }

    private static String stepIngredientText(RecipeStepIngredient usage) {
        RecipeIngredient recipeIngredient = usage.getRecipeIngredient();
        String unit = recipeIngredient.getUnit() == null ? null : recipeIngredient.getUnit().getName();
        return withAmount(recipeIngredient.getIngredient().getName(), RecipePdfFormatter.amount(usage.getQuantity(), unit));
    }

    private static String stepToolText(RecipeStepTool usage) {
        return withAmount(usage.getRecipeTool().getTool().getName(), RecipePdfFormatter.number(usage.getQuantity()));
    }

    private static String withAmount(String name, String amount) {
        return amount == null ? name : name + " (" + amount + ")";
    }

    private static <T> String joinUsages(List<T> usages, Function<T, String> toText) {
        return blankToNull(nullToEmpty(usages).stream().map(toText).collect(Collectors.joining(", ")));
    }

    private static String coverImageUrl(Recipe recipe) {
        return nullToEmpty(recipe.getImages()).stream()
                .sorted(Comparator.comparing(RecipeImage::getSortOrder, Comparator.nullsLast(Integer::compareTo)))
                .map(RecipeImage::getMedia)
                .map(RecipePdfDataLoader::imageUrl)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private static String imageUrl(Media media) {
        if (media == null || media.getType() != MediaType.IMAGE || media.getStatus() == MediaStatus.DELETING) {
            return null;
        }
        return blankToNull(media.getUrl());
    }

    private static boolean isOwner(Recipe recipe) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (recipe.getUser() == null || auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            return false;
        }
        return recipe.getUser().getUserId().toString().equals(jwt.getSubject());
    }

    private static boolean hasAnyRole(Set<String> roles) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> roles.contains(a.getAuthority()));
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static final class StepImageBudget {
        private int remaining;

        private StepImageBudget(int remaining) {
            this.remaining = remaining;
        }

        private List<String> take(List<String> images) {
            List<String> taken = List.copyOf(images.subList(0, Math.min(images.size(), remaining)));
            remaining -= taken.size();
            return taken;
        }
    }
}
