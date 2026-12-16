package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RecipePerformanceResponse(LocalDate from, LocalDate to, List<Item> items) {
    public record Item(
            UUID recipeId,
            String title,
            long viewers,
            long savers,
            BigDecimal saveRate,       // percent, null when there are too few viewers
            BigDecimal averageRating,
            long ratingCount
    ) {
    }
}
