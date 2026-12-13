package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record RatingSummaryResponse(List<ScoreCount> distribution, List<LowRated> lowRated) {
    public record ScoreCount(int score, long count) {
    }

    public record LowRated(UUID recipeId, String title, BigDecimal averageRating, long ratingCount) {
    }
}
