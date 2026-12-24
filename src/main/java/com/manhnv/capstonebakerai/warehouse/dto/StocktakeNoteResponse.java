package com.manhnv.capstonebakerai.warehouse.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.manhnv.capstonebakerai.warehouse.entity.StocktakeNote;

import java.util.Map;
import java.util.UUID;

/**
 * Stocktake note as returned by the API: every field of {@link StocktakeNote} stays at the top level
 * (same names and formats, via {@link JsonUnwrapped}), plus the full names of the users it references.
 * A name is null when its id is null or the user no longer exists.
 */
public record StocktakeNoteResponse(
        @JsonUnwrapped StocktakeNote note,
        String handleByName,
        String createdByName,
        String reviewedByName) {

    public static StocktakeNoteResponse of(StocktakeNote note, Map<UUID, String> userNames) {
        return new StocktakeNoteResponse(note,
                nameOf(userNames, note.getHandleBy()),
                nameOf(userNames, note.getCreatedBy()),
                nameOf(userNames, note.getReviewedBy()));
    }

    private static String nameOf(Map<UUID, String> userNames, UUID userId) {
        return userId == null ? null : userNames.get(userId);
    }
}
