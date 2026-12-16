package com.manhnv.capstonebakerai.report.dto.response;

import java.time.LocalDate;
import java.util.List;

public record RecipeEngagementResponse(LocalDate from, LocalDate to, Totals totals, List<Point> points) {
    public record Totals(long views, long viewers, long bookmarks) {
    }

    public record Point(LocalDate date, long views, long bookmarks) {
    }
}
