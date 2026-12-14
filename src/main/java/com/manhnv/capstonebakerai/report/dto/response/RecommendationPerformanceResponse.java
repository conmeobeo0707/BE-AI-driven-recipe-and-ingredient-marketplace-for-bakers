package com.manhnv.capstonebakerai.report.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record RecommendationPerformanceResponse(
        LocalDate from,
        LocalDate to,
        Share views,
        Share bookmarks,
        List<Point> points,
        List<Model> models
) {
    public record Share(long recommended, long total) {
    }

    public record Point(LocalDate date, long recommendedViews, long otherViews) {
    }

    /** Scores are only comparable inside one version: each version was tested on the data of its own training day. */
    public record Model(
            int version,
            boolean active,
            Instant trainedAt,
            int evalK,
            int testCustomers,
            Score baseline,
            Score defaults,
            Score trained
    ) {
    }

    public record Score(double hitRate, double mrr) {
    }
}
