package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record VideoCostResponse(LocalDate from, LocalDate to, Totals totals, List<Point> points, List<Video> videos) {

    public record Totals(BigDecimal credits, BigDecimal clipCredits, BigDecimal voiceCredits, BigDecimal renderCredits,
                         BigDecimal libraryCredits, long videos, BigDecimal averageCredits,
                         long newClips, long reusedClips, long unknownItems) {
    }

    public record Point(LocalDate date, BigDecimal credits, BigDecimal clipCredits, BigDecimal voiceCredits,
                        BigDecimal renderCredits) {
    }

    public record Video(UUID id, UUID recipeId, String recipeTitle, String createdBy, String status, Instant createdAt,
                        BigDecimal credits, BigDecimal clipCredits, BigDecimal voiceCredits, BigDecimal renderCredits,
                        long newClips, long reusedClips, long unknownItems) {
    }
}
