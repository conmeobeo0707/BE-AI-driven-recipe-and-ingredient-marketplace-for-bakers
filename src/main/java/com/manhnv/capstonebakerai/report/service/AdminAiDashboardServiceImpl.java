package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.recommendation.knowledge.entity.RecommendationModel;
import com.manhnv.capstonebakerai.recommendation.knowledge.repository.RecommendationModelRepository;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.AiConversionResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse.ErrorCount;
import com.manhnv.capstonebakerai.report.dto.response.AiReliabilityResponse.Feature;
import com.manhnv.capstonebakerai.report.dto.response.AiUsageResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse.Model;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse.Score;
import com.manhnv.capstonebakerai.report.dto.response.RecommendationPerformanceResponse.Share;
import com.manhnv.capstonebakerai.report.enums.AiErrorGroup;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository.ConversionCounts;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository.CustomerCounts;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository.DailyInteractions;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository.DailyUsage;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository.ImageOutcome;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository.VideoOutcome;
import com.manhnv.capstonebakerai.report.support.Percentages;
import com.manhnv.capstonebakerai.report.support.VnDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminAiDashboardServiceImpl implements AdminAiDashboardService {

    private final AdminAiDashboardRepository repository;
    private final RecommendationModelRepository modelRepository;

    @Override
    @Transactional(readOnly = true)
    public AiUsageResponse getUsage(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.ofSeries(from, to);
        Map<LocalDate, DailyUsage> byDay = repository.findDailyUsage(range.startInstant(), range.endInstant()).stream()
                .collect(Collectors.toMap(DailyUsage::getUsageDate, Function.identity()));
        List<AiUsageResponse.Point> points = range.days()
                .map(day -> {
                    DailyUsage usage = byDay.get(day);
                    return usage == null
                            ? new AiUsageResponse.Point(day, 0, 0)
                            : new AiUsageResponse.Point(day, usage.getIngredientImage(), usage.getRecipeVideo());
                })
                .toList();
        CustomerCounts customers = repository.countCustomers(
                range.startInstant(), range.endInstant(), range.startUtc(), range.endUtc());
        return new AiUsageResponse(range.from(), range.to(),
                new AiUsageResponse.Totals(
                        points.stream().mapToLong(AiUsageResponse.Point::ingredientImage).sum(),
                        points.stream().mapToLong(AiUsageResponse.Point::recipeVideo).sum(),
                        customers.getAiCustomers(),
                        customers.getActiveCustomers(),
                        Percentages.of(customers.getAiCustomers(), customers.getActiveCustomers())),
                points);
    }

    @Override
    @Transactional(readOnly = true)
    public AiReliabilityResponse getReliability(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.of(from, to);
        return new AiReliabilityResponse(range.from(), range.to(), List.of(videoFeature(range), imageFeature(range)));
    }

    private Feature videoFeature(VnDateRange range) {
        VideoOutcome outcome = repository.findVideoOutcome(range.startInstant(), range.endInstant());
        List<ErrorCount> errors = repository.findVideoErrors(range.startInstant(), range.endInstant()).stream()
                .map(row -> new ErrorCount(AiErrorGroup.of(row.getErrorCode()), row.getErrorCode(), row.getTotal()))
                .toList();
        BigDecimal median = outcome.getMedianSeconds();
        return new Feature(AiFeature.RECIPE_VIDEO, outcome.getSucceeded(), outcome.getFailed(),
                Percentages.of(outcome.getSucceeded(), outcome.getSucceeded() + outcome.getFailed()),
                median == null ? null : median.setScale(1, RoundingMode.HALF_UP),
                errors);
    }

    // Image recognition stores neither the cause of a failure nor its duration.
    private Feature imageFeature(VnDateRange range) {
        ImageOutcome outcome = repository.findImageOutcome(range.startInstant(), range.endInstant());
        List<ErrorCount> errors = outcome.getFailed() == 0
                ? List.of()
                : List.of(new ErrorCount(AiErrorGroup.UNKNOWN, null, outcome.getFailed()));
        return new Feature(AiFeature.INGREDIENT_IMAGE, outcome.getSucceeded(), outcome.getFailed(),
                Percentages.of(outcome.getSucceeded(), outcome.getSucceeded() + outcome.getFailed()),
                null, errors);
    }

    @Override
    @Transactional(readOnly = true)
    public AiConversionResponse getConversion(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.of(from, to);
        long windowDays = DashboardThresholds.AI_CONVERSION_WINDOW.toDays();
        // A recent use still has time left to lead to an order, so it is not judged yet.
        Instant judgedBefore = Instant.now().minus(DashboardThresholds.AI_CONVERSION_WINDOW);
        Instant end = range.endInstant().isBefore(judgedBefore) ? range.endInstant() : judgedBefore;
        ConversionCounts counts = repository.countConversion(range.startInstant(), end, windowDays);
        return new AiConversionResponse(range.from(), range.to(), windowDays,
                counts.getAiCustomers(), counts.getPurchasedCustomers(),
                Percentages.of(counts.getPurchasedCustomers(), counts.getAiCustomers()));
    }

    @Override
    @Transactional(readOnly = true)
    public RecommendationPerformanceResponse getRecommendationPerformance(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.ofSeries(from, to);
        List<DailyInteractions> daily = repository.findDailyInteractions(range.startInstant(), range.endInstant());
        Map<LocalDate, DailyInteractions> byDay = daily.stream()
                .collect(Collectors.toMap(DailyInteractions::getInteractionDate, Function.identity()));
        List<RecommendationPerformanceResponse.Point> points = range.days()
                .map(day -> {
                    DailyInteractions row = byDay.get(day);
                    return row == null
                            ? new RecommendationPerformanceResponse.Point(day, 0, 0)
                            : new RecommendationPerformanceResponse.Point(
                                    day, row.getRecommendedViews(), row.getOtherViews());
                })
                .toList();
        long recommendedViews = daily.stream().mapToLong(DailyInteractions::getRecommendedViews).sum();
        long otherViews = daily.stream().mapToLong(DailyInteractions::getOtherViews).sum();
        Share bookmarks = new Share(
                daily.stream().mapToLong(DailyInteractions::getRecommendedBookmarks).sum(),
                daily.stream().mapToLong(DailyInteractions::getBookmarks).sum());
        List<Model> models = modelRepository.findAll(Sort.by(Sort.Direction.DESC, "version")).stream()
                .map(AdminAiDashboardServiceImpl::toModel)
                .toList();
        return new RecommendationPerformanceResponse(range.from(), range.to(),
                new Share(recommendedViews, recommendedViews + otherViews), bookmarks, points, models);
    }

    private static Model toModel(RecommendationModel model) {
        return new Model(model.getVersion(), model.isActive(), model.getTrainedAt(),
                model.getEvalK(), model.getTestCustomers(),
                new Score(model.getBaselineHitRate(), model.getBaselineMrr()),
                new Score(model.getDefaultHitRate(), model.getDefaultMrr()),
                new Score(model.getTrainedHitRate(), model.getTrainedMrr()));
    }
}
