package com.manhnv.capstonebakerai.recipe.service.impl;

import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeIngredientRequest;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.recipe.helper.RecipeStepResourceHelper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepIngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepToolRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeToolRepository;
import com.manhnv.capstonebakerai.recommendation.event.RecommendationDataChangedEvent;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * {@link RecipeIngredientServiceImpl}: the ingredient lines of a published recipe decide its vegetarian status and
 * allergens in recommendations, so changing them must tell the recommender (after the commit).
 */
class RecipeIngredientRecommendationEventTest {

    private final RecipeIngredientRepository recipeIngredientRepository = mock(RecipeIngredientRepository.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private final RecipeIngredientServiceImpl service = new RecipeIngredientServiceImpl(recipeIngredientRepository,
            recipeRepository,
            new CatalogItemResolver(ingredientRepository, mock(ToolRepository.class), unitRepository,
                    mock(MeasurementUnitAliasRepository.class), new IngredientNormalizer()),
            new RecipeStepResourceHelper(mock(RecipeStepIngredientRepository.class), mock(RecipeStepToolRepository.class),
                    recipeIngredientRepository, mock(RecipeToolRepository.class)));

    private final Recipe published = Recipe.builder().id(UUID.randomUUID()).title("Bánh quy sữa")
            .recipeStatus(RecipeStatus.PUBLISHED).build();
    private final Recipe draft = Recipe.builder().id(UUID.randomUUID()).title("Bánh nháp")
            .recipeStatus(RecipeStatus.DRAFT).build();
    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Ingredient milk = Ingredient.builder().id(UUID.randomUUID()).name("Sữa tươi").build();
    private final MeasurementUnit gram = MeasurementUnit.builder().id(UUID.randomUUID()).name("g").build();
    private RecipeIngredient publishedLine;
    private RecipeIngredient draftLine;

    @BeforeEach
    void setUp() {
        service.setEventPublisher(eventPublisher);
        publishedLine = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(published).ingredient(flour)
                .quantity(new BigDecimal("200")).unit(gram).build();
        draftLine = RecipeIngredient.builder().id(UUID.randomUUID()).recipe(draft).ingredient(milk)
                .quantity(new BigDecimal("100")).unit(gram).build();
        for (Recipe recipe : List.of(published, draft)) {
            when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.of(recipe));
        }
        for (Ingredient ingredient : List.of(flour, milk)) {
            when(ingredientRepository.findById(ingredient.getId())).thenReturn(Optional.of(ingredient));
        }
        for (RecipeIngredient line : List.of(publishedLine, draftLine)) {
            when(recipeIngredientRepository.findById(line.getId())).thenReturn(Optional.of(line));
        }
        when(unitRepository.findById(gram.getId())).thenReturn(Optional.of(gram));
        when(recipeIngredientRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private RecipeIngredientRequest line(Recipe recipe, Ingredient ingredient, String grams) {
        return new RecipeIngredientRequest(recipe.getId(), ingredient.getId(), new BigDecimal(grams), gram.getId(), null);
    }

    // UTCID01
    @Test
    void publishedRecipe_addEditRemoveLine_shouldEachRebuildRecommendations() {
        service.create(line(published, milk, "100"));
        service.update(publishedLine.getId(), line(published, flour, "250"));
        service.delete(publishedLine.getId());

        verify(eventPublisher, times(3)).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // UTCID02
    @Test
    void lineMovedOutOfAPublishedRecipe_shouldRebuildRecommendations() {
        // The line leaves a published recipe for a draft one: the published recipe lost an ingredient.
        service.update(publishedLine.getId(), line(draft, flour, "200"));

        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // UTCID03
    @Test
    void lineMovedIntoAPublishedRecipe_shouldRebuildRecommendations() {
        service.update(draftLine.getId(), line(published, milk, "100"));

        verify(eventPublisher).publishEvent(any(RecommendationDataChangedEvent.class));
    }

    // UTCID04
    @Test
    void draftRecipe_addEditRemoveLine_shouldLeaveRecommendationsAlone() {
        service.create(line(draft, flour, "200"));
        service.update(draftLine.getId(), line(draft, milk, "150"));
        service.delete(draftLine.getId());

        verify(eventPublisher, never()).publishEvent(any());
    }

    // UTCID05
    @Test
    void recipeChangeEvent_shouldNameNoIngredient() {
        // A recipe changed, not one ingredient: the recommender must drop its caches without checking usage.
        service.delete(publishedLine.getId());

        var events = org.mockito.ArgumentCaptor.forClass(RecommendationDataChangedEvent.class);
        verify(eventPublisher).publishEvent(events.capture());
        assertThat(events.getValue().ingredientId()).isNull();
    }

    // UTCID06
    @Test
    void builtWithoutAPublisher_shouldStillWork() {
        // Code that builds the service with its constructor alone (no Spring) gets a publisher that does nothing.
        RecipeIngredientServiceImpl plain = new RecipeIngredientServiceImpl(recipeIngredientRepository, recipeRepository,
                new CatalogItemResolver(ingredientRepository, mock(ToolRepository.class), unitRepository,
                        mock(MeasurementUnitAliasRepository.class), new IngredientNormalizer()),
                new RecipeStepResourceHelper(mock(RecipeStepIngredientRepository.class),
                        mock(RecipeStepToolRepository.class), recipeIngredientRepository, mock(RecipeToolRepository.class)));

        assertThat(plain.create(line(published, milk, "100")).getRecipeId()).isEqualTo(published.getId());
        verify(eventPublisher, never()).publishEvent(any());
    }
}
