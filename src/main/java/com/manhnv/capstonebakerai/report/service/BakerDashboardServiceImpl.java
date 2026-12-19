package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse.Item;
import com.manhnv.capstonebakerai.report.dto.response.ContentGapResponse;
import com.manhnv.capstonebakerai.report.dto.response.RatingSummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipeEngagementResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipePerformanceResponse;
import com.manhnv.capstonebakerai.report.dto.response.VideoCostResponse;
import com.manhnv.capstonebakerai.report.enums.BakerTodoKey;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.DailyEngagement;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.DailyVideoCost;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.LevelTotal;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.ScoreTotal;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.TodoCounts;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository.VideoCostSums;
import com.manhnv.capstonebakerai.report.support.Percentages;
import com.manhnv.capstonebakerai.report.support.VnDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class BakerDashboardServiceImpl implements BakerDashboardService {

    private static final int MIN_SCORE = 1;
    private static final int MAX_SCORE = 5;
    private static final String UNKNOWN_LEVEL = "UNKNOWN";

    private final BakerDashboardRepository repository;

    @Override
    @Transactional(readOnly = true)
    public BakerTodoResponse getTodo(UUID currentUserId, DashboardScope scope) {
        TodoCounts counts = repository.countTodo(
                currentUserId,
                scope == DashboardScope.ALL,
                LocalDateTime.now(ZoneOffset.UTC).minus(DashboardThresholds.STALE_DRAFT_AGE)
        );
        return new BakerTodoResponse(Arrays.stream(BakerTodoKey.values())
                .map(key -> new Item(key, countOf(key, counts)))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public RecipeEngagementResponse getEngagement(UUID currentUserId, DashboardScope scope,
                                                  LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.ofSeries(from, to);
        boolean all = scope == DashboardScope.ALL;
        List<DailyEngagement> daily = repository.findDailyEngagement(
                currentUserId, all, range.startInstant(), range.endInstant());
        Map<LocalDate, DailyEngagement> byDay = daily.stream()
                .collect(Collectors.toMap(DailyEngagement::getInteractionDate, Function.identity()));
        return new RecipeEngagementResponse(range.from(), range.to(),
                new RecipeEngagementResponse.Totals(
                        daily.stream().mapToLong(DailyEngagement::getViews).sum(),
                        repository.countViewers(currentUserId, all, range.startInstant(), range.endInstant()),
                        daily.stream().mapToLong(DailyEngagement::getBookmarks).sum()),
                range.days()
                        .map(day -> {
                            DailyEngagement row = byDay.get(day);
                            return row == null
                                    ? new RecipeEngagementResponse.Point(day, 0, 0)
                                    : new RecipeEngagementResponse.Point(day, row.getViews(), row.getBookmarks());
                        })
                        .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public RecipePerformanceResponse getPerformance(UUID currentUserId, DashboardScope scope,
                                                    LocalDate from, LocalDate to, int limit) {
        VnDateRange range = VnDateRange.of(from, to);
        return new RecipePerformanceResponse(range.from(), range.to(), repository.findPerformance(
                        currentUserId, scope == DashboardScope.ALL, range.startInstant(), range.endInstant(), limit)
                .stream()
                .map(row -> new RecipePerformanceResponse.Item(
                        row.getRecipeId(), row.getTitle(), row.getViewers(), row.getSavers(),
                        row.getViewers() < DashboardThresholds.MIN_VIEWERS_FOR_SAVE_RATE
                                ? null : Percentages.of(row.getSavers(), row.getViewers()),
                        row.getAverageRating().setScale(2, RoundingMode.HALF_UP), row.getRatingCount()))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public RatingSummaryResponse getRatingSummary(UUID currentUserId, DashboardScope scope) {
        boolean all = scope == DashboardScope.ALL;
        Map<Integer, Long> byScore = repository.countRatingsByScore(currentUserId, all).stream()
                .collect(Collectors.toMap(ScoreTotal::getScore, ScoreTotal::getTotal));
        return new RatingSummaryResponse(
                IntStream.rangeClosed(MIN_SCORE, MAX_SCORE)
                        .mapToObj(score -> new RatingSummaryResponse.ScoreCount(score, byScore.getOrDefault(score, 0L)))
                        .toList(),
                repository.findLowRated(currentUserId, all,
                                DashboardThresholds.MIN_RATINGS_FOR_LOW_RATING, DashboardThresholds.LOW_RATING_SCORE,
                                DashboardThresholds.LOW_RATED_LIMIT).stream()
                        .map(row -> new RatingSummaryResponse.LowRated(row.getRecipeId(), row.getTitle(),
                                row.getAverageRating().setScale(2, RoundingMode.HALF_UP), row.getRatingCount()))
                        .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ContentGapResponse getContentGap() {
        Instant since = Instant.now().minus(DashboardThresholds.CONTENT_GAP_WINDOW);
        return new ContentGapResponse(
                repository.findCategoryDemand(since).stream()
                        .map(row -> new ContentGapResponse.Category(
                                row.getCategoryId(), row.getName(), row.getRecipes(), row.getViews(),
                                BigDecimal.valueOf(row.getViews())
                                        .divide(BigDecimal.valueOf(row.getRecipes()), 1, RoundingMode.HALF_UP)))
                        .toList(),
                countEveryLevel(repository.countCustomersBySkill(),
                        Stream.concat(Arrays.stream(SkillLevel.values()).map(Enum::name), Stream.of(UNKNOWN_LEVEL))),
                countEveryLevel(repository.countRecipesByDifficulty(),
                        Arrays.stream(DifficultyEnum.values()).map(Enum::name)));
    }

    @Override
    @Transactional(readOnly = true)
    public VideoCostResponse getVideoCosts(UUID currentUserId, DashboardScope scope,
                                           LocalDate from, LocalDate to, int limit) {
        VnDateRange range = VnDateRange.ofSeries(from, to);
        boolean all = scope == DashboardScope.ALL;
        List<DailyVideoCost> daily = repository.findDailyVideoCost(
                currentUserId, all, range.startInstant(), range.endInstant());
        Map<LocalDate, DailyVideoCost> byDay = daily.stream()
                .collect(Collectors.toMap(DailyVideoCost::getCostDate, Function.identity()));

        BigDecimal credits = sum(daily, VideoCostSums::getCredits);
        BigDecimal libraryCredits = sum(daily, VideoCostSums::getLibraryCredits);
        long videos = repository.countVideosWithCost(currentUserId, all, range.startInstant(), range.endInstant());
        return new VideoCostResponse(range.from(), range.to(),
                new VideoCostResponse.Totals(
                        credits,
                        sum(daily, VideoCostSums::getClipCredits),
                        sum(daily, VideoCostSums::getVoiceCredits),
                        sum(daily, VideoCostSums::getRenderCredits),
                        libraryCredits, videos,
                        videos == 0 ? null : credits.subtract(libraryCredits)
                                .divide(BigDecimal.valueOf(videos), 2, RoundingMode.HALF_UP),
                        daily.stream().mapToLong(VideoCostSums::getNewClips).sum(),
                        daily.stream().mapToLong(VideoCostSums::getReusedClips).sum(),
                        daily.stream().mapToLong(VideoCostSums::getUnknownItems).sum()),
                range.days()
                        .map(day -> {
                            DailyVideoCost row = byDay.get(day);
                            return row == null
                                    ? new VideoCostResponse.Point(day, BigDecimal.ZERO, BigDecimal.ZERO,
                                    BigDecimal.ZERO, BigDecimal.ZERO)
                                    : new VideoCostResponse.Point(day, row.getCredits(), row.getClipCredits(),
                                    row.getVoiceCredits(), row.getRenderCredits());
                        })
                        .toList(),
                repository.findVideoCosts(currentUserId, all, range.startInstant(), range.endInstant(), limit).stream()
                        .map(row -> new VideoCostResponse.Video(row.getRenderId(), row.getRecipeId(),
                                row.getRecipeTitle(), row.getCreatedBy(), row.getStatus(), row.getFirstCostAt(),
                                row.getCredits(), row.getClipCredits(), row.getVoiceCredits(), row.getRenderCredits(),
                                row.getNewClips(), row.getReusedClips(), row.getUnknownItems()))
                        .toList());
    }

    private static BigDecimal sum(List<DailyVideoCost> rows, Function<VideoCostSums, BigDecimal> amount) {
        return rows.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static List<ContentGapResponse.KeyCount> countEveryLevel(List<LevelTotal> rows, Stream<String> levels) {
        Map<String, Long> totals = rows.stream().collect(Collectors.toMap(
                row -> row.getLevel() == null ? UNKNOWN_LEVEL : row.getLevel(), LevelTotal::getTotal));
        return levels.map(level -> new ContentGapResponse.KeyCount(level, totals.getOrDefault(level, 0L))).toList();
    }

    private static long countOf(BakerTodoKey key, TodoCounts counts) {
        return switch (key) {
            case UNANSWERED_COMMENT -> counts.getUnansweredComment();
            case INGREDIENT_APPROVAL -> counts.getIngredientApproval();
            case TOOL_APPROVAL -> counts.getToolApproval();
            case UNIT_APPROVAL -> counts.getUnitApproval();
            case VEGETARIAN_TAG -> counts.getVegetarianTag();
            case VIDEO_FAILED -> counts.getVideoFailed();
            case STALE_DRAFT -> counts.getStaleDraft();
        };
    }
}
