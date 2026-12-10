package com.manhnv.capstonebakerai.recipe.helper;

import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.event.RecipeDeletingEvent;
import com.manhnv.capstonebakerai.recipe.repository.RecipeImageRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepImageRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class RecipeDeletionHelper {

    private static final String STEP_IDS = "(select s.id from RecipeStep s where s.recipe.id = :recipeId)";

    private static final List<String> DELETE_STATEMENTS = List.of(
            "delete from RecipeStepIngredient x where x.recipeStep.id in " + STEP_IDS,
            "delete from RecipeStepTool x where x.recipeStep.id in " + STEP_IDS,
            "delete from RecipeStepImage x where x.recipeStep.id in " + STEP_IDS,
            "delete from RecipeStep x where x.recipe.id = :recipeId",
            "delete from RecipeIngredient x where x.recipe.id = :recipeId",
            "delete from RecipeTool x where x.recipe.id = :recipeId",
            "delete from RecipeImage x where x.recipe.id = :recipeId",
            "update RecipeComment x set x.parent = null where x.recipe.id = :recipeId",
            "delete from RecipeComment x where x.recipe.id = :recipeId",
            "delete from RecipeRating x where x.recipe.id = :recipeId",
            "delete from RecipeBookmark x where x.recipe.id = :recipeId",
            "delete from RecipeInteraction x where x.recipe.id = :recipeId",
            "delete from Recipe x where x.id = :recipeId"
    );

    private final RecipeImageRepository recipeImageRepository;
    private final RecipeStepImageRepository recipeStepImageRepository;
    private final RecipeMediaHelper mediaHelper;
    private final ApplicationEventPublisher eventPublisher;

    @PersistenceContext
    private EntityManager entityManager;

    public void hardDelete(Recipe recipe) {
        UUID recipeId = recipe.getId();

        Set<UUID> mediaIds = new LinkedHashSet<>();
        if (recipe.getMedia() != null) mediaIds.add(recipe.getMedia().getId());
        mediaIds.addAll(recipeImageRepository.findMediaIdsByRecipeId(recipeId));
        mediaIds.addAll(recipeStepImageRepository.findMediaIdsByRecipeId(recipeId));

        List<Media> medias = new ArrayList<>(mediaHelper.loadMediaMap(mediaIds).values());
        mediaHelper.detachMedia(medias);
        entityManager.flush();

        // Other modules delete their rows that reference this recipe (synchronous, same transaction).
        eventPublisher.publishEvent(new RecipeDeletingEvent(recipeId));
        for (String statement : DELETE_STATEMENTS) {
            entityManager.createQuery(statement)
                    .setParameter("recipeId", recipeId)
                    .executeUpdate();
        }
        entityManager.clear();

        mediaHelper.deleteMediaAfterCommit(new ArrayList<>(mediaIds));
    }
}
