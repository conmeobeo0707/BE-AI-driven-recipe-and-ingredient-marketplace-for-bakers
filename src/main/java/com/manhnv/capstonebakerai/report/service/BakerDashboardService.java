package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.dto.response.ContentGapResponse;
import com.manhnv.capstonebakerai.report.dto.response.RatingSummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipeEngagementResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipePerformanceResponse;
import com.manhnv.capstonebakerai.report.dto.response.VideoCostResponse;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;

import java.time.LocalDate;
import java.util.UUID;

public interface BakerDashboardService {
    BakerTodoResponse getTodo(UUID currentUserId, DashboardScope scope);

    RecipeEngagementResponse getEngagement(UUID currentUserId, DashboardScope scope, LocalDate from, LocalDate to);

    RecipePerformanceResponse getPerformance(UUID currentUserId, DashboardScope scope,
                                             LocalDate from, LocalDate to, int limit);

    RatingSummaryResponse getRatingSummary(UUID currentUserId, DashboardScope scope);

    ContentGapResponse getContentGap();

    VideoCostResponse getVideoCosts(UUID currentUserId, DashboardScope scope, LocalDate from, LocalDate to, int limit);
}
