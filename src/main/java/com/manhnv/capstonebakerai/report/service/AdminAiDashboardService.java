package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.AiConversionResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiUsageResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse;

import java.time.LocalDate;

public interface AdminAiDashboardService {
    AiUsageResponse getUsage(LocalDate from, LocalDate to);

    AiReliabilityResponse getReliability(LocalDate from, LocalDate to);

    AiConversionResponse getConversion(LocalDate from, LocalDate to);

    RecommendationPerformanceResponse getRecommendationPerformance(LocalDate from, LocalDate to);
}
