package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AiUsageResponse(LocalDate from, LocalDate to, Totals totals, List<Point> points) {
    public record Totals(
            long ingredientImage,
            long recipeVideo,
            long aiCustomers,
            long activeCustomers,
            BigDecimal adoptionRate    // aiCustomers / activeCustomers in percent, null when nobody was active
    ) {
    }

    public record Point(LocalDate date, long ingredientImage, long recipeVideo) {
    }
}
