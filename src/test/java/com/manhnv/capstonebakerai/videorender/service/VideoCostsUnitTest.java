package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.entity.VideoCostEntry;
import com.manhnv.capstonebakerai.videorender.repository.VideoCostEntryRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VideoCostsUnitTest {

    private final VideoCostEntryRepository entries = mock(VideoCostEntryRepository.class);
    private final RecipeRepository recipes = mock(RecipeRepository.class);
    private final ShotstackService shotstack = mock(ShotstackService.class);
    private final VideoCosts costs = new VideoCosts(entries, recipes, shotstack);
    private final VideoCosts.Payer payer =
            new VideoCosts.Payer(UUID.randomUUID(), UUID.randomUUID(), "Bánh flan", UUID.randomUUID());

    private VideoCostEntry saved() {
        ArgumentCaptor<VideoCostEntry> entry = ArgumentCaptor.forClass(VideoCostEntry.class);
        verify(entries).saveAndFlush(entry.capture());
        return entry.getValue();
    }

    // UTCID01
    @Test
    void record_newCost_shouldSaveItForTheVideo() {
        costs.record(payer, VideoCostEntry.CLIP, 0.69449, "g-1");
        VideoCostEntry entry = saved();
        assertThat(entry.getCredits()).isEqualByComparingTo("0.6945");
        assertThat(entry.getRenderId()).isEqualTo(payer.renderId());
        assertThat(entry.getUserId()).isEqualTo(payer.userId());
        assertThat(entry.getRecipeTitle()).isEqualTo("Bánh flan");
    }

    // UTCID02
    @Test
    void record_sameReference_shouldCountOnce() {
        when(entries.existsByReference("g-1")).thenReturn(true);
        costs.record(payer, VideoCostEntry.CLIP, 1.0, "g-1");
        verify(entries, never()).saveAndFlush(any());
    }

    // UTCID03
    @Test
    void record_databaseDown_shouldNotBreakTheVideo() {
        when(entries.saveAndFlush(any())).thenThrow(new IllegalStateException("down"));
        assertThatCode(() -> costs.record(payer, VideoCostEntry.CLIP, 1.0, "g-1")).doesNotThrowAnyException();
    }

    // UTCID01
    @Test
    void quote_sameKind_shouldAskShotstackOnce() {
        when(shotstack.quote(any())).thenReturn(0.4);
        assertThat(costs.quote("clip 5s", Map.of())).isEqualTo(0.4);
        assertThat(costs.quote("clip 5s", Map.of())).isEqualTo(0.4);
        verify(shotstack, times(1)).quote(any());
    }

    // UTCID02
    @Test
    void quote_shotstackFails_shouldBeUnknown() {
        when(shotstack.quote(any())).thenThrow(new IllegalStateException("down"));
        assertThat(costs.quote("clip 5s", Map.of())).isNull();
    }

    // UTCID01
    @Test
    void recordRender_ninetySeconds_shouldCostOneAndAHalfCredits() {
        RecipeVideoRender render = RecipeVideoRender.builder().id(UUID.randomUUID()).recipeId(UUID.randomUUID())
                .renderId("r-1").status("PROCESSING").build();
        when(recipes.findById(render.getRecipeId())).thenReturn(Optional.of(Recipe.builder().title("Bánh flan").build()));
        costs.recordRender(render, 90.0);
        VideoCostEntry entry = saved();
        assertThat(entry.getType()).isEqualTo(VideoCostEntry.RENDER);
        assertThat(entry.getCredits()).isEqualByComparingTo("1.5");
        assertThat(entry.getReference()).isEqualTo("r-1");
        assertThat(entry.getRecipeTitle()).isEqualTo("Bánh flan");
    }

    // UTCID01
    @Test
    void refund_failedGeneration_shouldRemoveItsCost() {
        costs.refund("g-1");
        verify(entries).deleteByReference("g-1");
        costs.refund(null);
        verify(entries, times(1)).deleteByReference(anyString());
    }
}
