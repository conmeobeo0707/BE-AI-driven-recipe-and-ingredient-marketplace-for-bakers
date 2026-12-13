package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.recommendation.knowledge.entity.RecommendationModel;
import com.manhnv.capstonebakerai.recommendation.knowledge.repository.RecommendationModelRepository;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse.ErrorCount;
import com.manhnv.capstonebakerai.report.dto.response.AiUsageResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse.Score;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse.Share;
import com.manhnv.capstonebakerai.report.enums.AiErrorGroup;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAiDashboardServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    private AdminAiDashboardRepository repository;
    private RecommendationModelRepository modelRepository;
    private AdminAiDashboardService service;

    @BeforeEach
    void setUp() {
        repository = mock(AdminAiDashboardRepository.class);
        modelRepository = mock(RecommendationModelRepository.class);
        service = new AdminAiDashboardServiceImpl(repository, modelRepository);
    }

    @Test
    void usageFillsMissingDaysWithZero() {
        var usage = mock(AdminAiDashboardRepository.DailyUsage.class);
        when(usage.getUsageDate()).thenReturn(DAY.plusDays(1));
        when(usage.getIngredientImage()).thenReturn(4L);
        when(usage.getRecipeVideo()).thenReturn(2L);
        when(repository.findDailyUsage(any(), any())).thenReturn(List.of(usage));
        mockCustomers(1, 3);

        AiUsageResponse response = service.getUsage(DAY, DAY.plusDays(2));

        assertEquals(List.of(
                new AiUsageResponse.Point(DAY, 0, 0),
                new AiUsageResponse.Point(DAY.plusDays(1), 4, 2),
                new AiUsageResponse.Point(DAY.plusDays(2), 0, 0)), response.points());
        assertEquals(new AiUsageResponse.Totals(4, 2, 1, 3, new BigDecimal("33.3")), response.totals());
    }

    @Test
    void adoptionRateIsNullWithoutActiveCustomers() {
        mockCustomers(0, 0);

        assertNull(service.getUsage(DAY, DAY).totals().adoptionRate());
    }

    @Test
    void reliabilityGroupsVideoErrorsAndMarksImageErrorsAsUnknown() {
        var video = mock(AdminAiDashboardRepository.VideoOutcome.class);
        when(video.getSucceeded()).thenReturn(7L);
        when(video.getFailed()).thenReturn(3L);
        when(video.getMedianSeconds()).thenReturn(new BigDecimal("41.96"));
        var image = mock(AdminAiDashboardRepository.ImageOutcome.class);
        when(image.getSucceeded()).thenReturn(18L);
        when(image.getFailed()).thenReturn(2L);
        var error = mock(AdminAiDashboardRepository.ErrorTotal.class);
        when(error.getErrorCode()).thenReturn("AI_TIMEOUT");
        when(error.getTotal()).thenReturn(3L);
        when(repository.findVideoOutcome(any(), any())).thenReturn(video);
        when(repository.findImageOutcome(any(), any())).thenReturn(image);
        when(repository.findVideoErrors(any(), any())).thenReturn(List.of(error));

        AiReliabilityResponse response = service.getReliability(DAY, DAY);

        assertEquals(List.of(
                new AiReliabilityResponse.Feature(AiFeature.RECIPE_VIDEO, 7, 3, new BigDecimal("70.0"),
                        new BigDecimal("42.0"), List.of(new ErrorCount(AiErrorGroup.SYSTEM, "AI_TIMEOUT", 3))),
                new AiReliabilityResponse.Feature(AiFeature.INGREDIENT_IMAGE, 18, 2, new BigDecimal("90.0"),
                        null, List.of(new ErrorCount(AiErrorGroup.UNKNOWN, null, 2)))
        ), response.features());
    }

    @Test
    void recommendationSharesAddUpTheDaysAndModelsKeepTheirOwnScores() {
        var row = mock(AdminAiDashboardRepository.DailyInteractions.class);
        when(row.getInteractionDate()).thenReturn(DAY);
        when(row.getRecommendedViews()).thenReturn(3L);
        when(row.getOtherViews()).thenReturn(7L);
        when(row.getRecommendedBookmarks()).thenReturn(1L);
        when(row.getBookmarks()).thenReturn(4L);
        when(repository.findDailyInteractions(any(), any())).thenReturn(List.of(row));
        RecommendationModel model = new RecommendationModel();
        model.setVersion(2);
        model.setActive(true);
        model.setBaselineHitRate(0.1);
        model.setDefaultHitRate(0.2);
        model.setTrainedHitRate(0.3);
        model.setBaselineMrr(0.01);
        model.setDefaultMrr(0.02);
        model.setTrainedMrr(0.03);
        when(modelRepository.findAll(any(Sort.class))).thenReturn(List.of(model));

        RecommendationPerformanceResponse response = service.getRecommendationPerformance(DAY, DAY.plusDays(1));

        assertEquals(new Share(3, 10), response.views());
        assertEquals(new Share(1, 4), response.bookmarks());
        assertEquals(List.of(
                new RecommendationPerformanceResponse.Point(DAY, 3, 7),
                new RecommendationPerformanceResponse.Point(DAY.plusDays(1), 0, 0)), response.points());
        var returned = response.models().get(0);
        assertEquals(new Score(0.1, 0.01), returned.baseline());
        assertEquals(new Score(0.2, 0.02), returned.defaults());
        assertEquals(new Score(0.3, 0.03), returned.trained());
    }

    private void mockCustomers(long ai, long active) {
        var customers = mock(AdminAiDashboardRepository.CustomerCounts.class);
        when(customers.getAiCustomers()).thenReturn(ai);
        when(customers.getActiveCustomers()).thenReturn(active);
        when(repository.countCustomers(any(), any(), any(), any())).thenReturn(customers);
    }
}
