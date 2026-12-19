package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.entity.VideoCostEntry;
import com.manhnv.capstonebakerai.videorender.repository.VideoCostEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the Shotstack credits each video spends, for the baker dashboard. Bookkeeping only: nothing here ever
 * throws, so a video is never lost because its cost could not be written down.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VideoCosts {

    /** Shotstack charges one credit per minute of rendered video, counted by the second. */
    private static final double RENDER_CREDITS_PER_SECOND = 1 / 60.0;

    private final VideoCostEntryRepository entryRepository;
    private final RecipeRepository recipeRepository;
    private final ShotstackService shotstackService;

    /** Prices already asked for today, so making many clips doesn't double the calls to Shotstack. */
    private final Map<String, Double> quotes = new ConcurrentHashMap<>();

    /** The video a cost belongs to. */
    public record Payer(UUID renderId, UUID recipeId, String recipeTitle, UUID userId) {
        /** Clips an admin makes (again) for the library: no video pays for them. */
        public static final Payer LIBRARY = new Payer(null, null, null, null);
    }

    /** Credits a generation request costs; null when Shotstack doesn't say. */
    public Double quote(Map<String, Object> request) {
        try {
            return shotstackService.quote(request);
        } catch (RuntimeException e) {
            log.warn("Could not get the price of a generation", e);
            return null;
        }
    }

    /** As {@link #quote(Map)}, asked once a day for requests of the same {@code kind} (same price). */
    public Double quote(String kind, Map<String, Object> request) {
        String key = LocalDate.now() + " " + kind;
        Double known = quotes.get(key);
        if (known != null) return known;
        Double credits = quote(request);
        if (credits != null) quotes.put(key, credits);
        return credits;
    }

    /** Records one cost; {@code credits} null means it is unknown. A {@code reference} is only recorded once. */
    public void record(Payer payer, String type, Double credits, String reference) {
        try {
            if (entryRepository.existsByReference(reference)) return;
            String title = payer.recipeTitle();
            entryRepository.saveAndFlush(VideoCostEntry.builder()
                    .type(type).reference(reference)
                    .credits(credits == null ? null : BigDecimal.valueOf(credits).setScale(4, RoundingMode.HALF_UP))
                    .renderId(payer.renderId()).recipeId(payer.recipeId()).userId(payer.userId())
                    .recipeTitle(title == null || title.length() <= 500 ? title : title.substring(0, 500))
                    .build());
        } catch (DataIntegrityViolationException e) {
            log.debug("Video cost {} was recorded meanwhile", reference);
        } catch (RuntimeException e) {
            log.warn("Could not record video cost {} {}", type, reference, e);
        }
    }

    /** The video a recorded cost was counted for; the library when unknown. */
    public Payer payerOf(String reference) {
        try {
            return entryRepository.findByReference(reference)
                    .map(e -> new Payer(e.getRenderId(), e.getRecipeId(), e.getRecipeTitle(), e.getUserId()))
                    .orElse(Payer.LIBRARY);
        } catch (RuntimeException e) {
            log.warn("Could not read video cost {}", reference, e);
            return Payer.LIBRARY;
        }
    }

    /** Takes back a generation that failed later: Shotstack does not charge for those. */
    public void refund(String reference) {
        if (reference == null) return;
        try {
            entryRepository.deleteByReference(reference);
        } catch (RuntimeException e) {
            log.warn("Could not take back video cost {}", reference, e);
        }
    }

    /** @param billedSeconds seconds Shotstack charges for (0 in the sandbox); null when it doesn't say */
    public void recordRender(RecipeVideoRender render, Double billedSeconds) {
        String title = null;
        try {
            title = recipeRepository.findById(render.getRecipeId()).map(Recipe::getTitle).orElse(null);
        } catch (RuntimeException e) {
            log.warn("Could not read the recipe of render {}", render.getId(), e);
        }
        record(new Payer(render.getId(), render.getRecipeId(), title, render.getUserId()), VideoCostEntry.RENDER,
                billedSeconds == null ? null : billedSeconds * RENDER_CREDITS_PER_SECOND, render.getRenderId());
    }
}
