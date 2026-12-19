package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.ContentGapResponse.KeyCount;
import com.manhnv.capstonebakerai.report.dto.response.CustomerActivityResponse;
import com.manhnv.capstonebakerai.report.dto.response.CustomerFunnelResponse;
import com.manhnv.capstonebakerai.report.dto.response.ExpirySummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.ExpirySummaryResponse.Bucket;
import com.manhnv.capstonebakerai.report.dto.response.RatingSummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.RecipeEngagementResponse;
import com.manhnv.capstonebakerai.report.dto.response.RestockListResponse;
import com.manhnv.capstonebakerai.report.enums.CustomerFunnelStep;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;
import com.manhnv.capstonebakerai.report.repository.AdminCustomerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DashboardDetailServicesTest {

    private static final UUID USER = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    @Test
    void funnelReturnsTheStepsInOrder() {
        var repository = mock(AdminCustomerDashboardRepository.class);
        var counts = mock(AdminCustomerDashboardRepository.FunnelCounts.class);
        when(counts.getRegistered()).thenReturn(5L);
        when(counts.getVerified()).thenReturn(4L);
        when(counts.getEngaged()).thenReturn(3L);
        when(counts.getPurchased()).thenReturn(2L);
        when(counts.getRepurchased()).thenReturn(1L);
        when(repository.countFunnel(any(), any())).thenReturn(counts);

        CustomerFunnelResponse response = new AdminCustomerDashboardServiceImpl(repository).getFunnel(DAY, DAY);

        assertEquals(List.of(CustomerFunnelStep.values()),
                response.steps().stream().map(CustomerFunnelResponse.Step::key).toList());
        assertEquals(List.of(5L, 4L, 3L, 2L, 1L),
                response.steps().stream().map(CustomerFunnelResponse.Step::count).toList());
    }

    @Test
    void activityFillsMissingDaysAndKeepsTheDistinctTotal() {
        var repository = mock(AdminCustomerDashboardRepository.class);
        var registrations = mock(AdminCustomerDashboardRepository.DailyRegistrations.class);
        when(registrations.getRegisteredDate()).thenReturn(DAY);
        when(registrations.getTotal()).thenReturn(3L);
        when(registrations.getVerified()).thenReturn(2L);
        var first = active(DAY, 4);
        var second = active(DAY.plusDays(2), 4);
        when(repository.findDailyRegistrations(any(), any())).thenReturn(List.of(registrations));
        when(repository.findDailyActive(any(), any(), any(), any())).thenReturn(List.of(first, second));
        when(repository.countActive(any(), any(), any(), any())).thenReturn(5L);

        CustomerActivityResponse response =
                new AdminCustomerDashboardServiceImpl(repository).getActivity(DAY, DAY.plusDays(2));

        assertEquals(new CustomerActivityResponse.Totals(3, 2, 5), response.totals());
        assertEquals(List.of(
                new CustomerActivityResponse.Point(DAY, 3, 4),
                new CustomerActivityResponse.Point(DAY.plusDays(1), 0, 0),
                new CustomerActivityResponse.Point(DAY.plusDays(2), 0, 4)), response.points());
    }

    @Test
    void expiryBucketsDoNotOverlap() {
        var repository = mock(StaffDashboardRepository.class);
        var counts = mock(StaffDashboardRepository.ExpiryCounts.class);
        when(counts.getExpiredWithoutDisposal()).thenReturn(1L);
        when(counts.getExpiredPendingDisposal()).thenReturn(2L);
        when(counts.getUrgent()).thenReturn(3L);
        when(counts.getSoon()).thenReturn(4L);
        when(counts.getWatch()).thenReturn(5L);
        when(repository.countLotsByExpiry(any(), any(), any(), any())).thenReturn(counts);

        ExpirySummaryResponse response = new StaffDashboardServiceImpl(repository).getExpirySummary();

        assertEquals(new ExpirySummaryResponse(1, 2,
                List.of(new Bucket(0, 7, 3), new Bucket(8, 14, 4), new Bucket(15, 30, 5))), response);
    }

    @Test
    void restockDaysLeftComesFromUnroundedSalesAndIsNullWithoutSales() {
        var repository = mock(StaffDashboardRepository.class);
        var selling = restock("10", "1");
        var unsold = restock("0", "0");
        when(repository.findProductsToRestock(any(), anyInt(), anyInt(), anyInt())).thenReturn(List.of(selling, unsold));

        List<RestockListResponse.Item> items = new StaffDashboardServiceImpl(repository).getRestockList(10).items();

        assertEquals(new BigDecimal("0.03"), items.get(0).dailySales());
        assertEquals(new BigDecimal("300.0"), items.get(0).daysLeft());
        assertEquals(new BigDecimal("0.00"), items.get(1).dailySales());
        assertNull(items.get(1).daysLeft());
    }

    @Test
    void engagementFillsMissingDays() {
        var repository = mock(BakerDashboardRepository.class);
        var row = mock(BakerDashboardRepository.DailyEngagement.class);
        when(row.getInteractionDate()).thenReturn(DAY.plusDays(1));
        when(row.getViews()).thenReturn(6L);
        when(row.getBookmarks()).thenReturn(2L);
        when(repository.findDailyEngagement(any(), anyBoolean(), any(), any())).thenReturn(List.of(row));
        when(repository.countViewers(any(), anyBoolean(), any(), any())).thenReturn(4L);

        RecipeEngagementResponse response = new BakerDashboardServiceImpl(repository)
                .getEngagement(USER, DashboardScope.ALL, DAY, DAY.plusDays(1));

        assertEquals(new RecipeEngagementResponse.Totals(6, 4, 2), response.totals());
        assertEquals(List.of(
                new RecipeEngagementResponse.Point(DAY, 0, 0),
                new RecipeEngagementResponse.Point(DAY.plusDays(1), 6, 2)), response.points());
    }

    @Test
    void videoCostsFillEmptyDaysAndLeaveLibraryClipsOutOfTheAverage() {
        var repository = mock(BakerDashboardRepository.class);
        var day = mock(BakerDashboardRepository.DailyVideoCost.class);
        when(day.getCostDate()).thenReturn(DAY.plusDays(1));
        when(day.getCredits()).thenReturn(new BigDecimal("10"));
        when(day.getClipCredits()).thenReturn(new BigDecimal("7"));
        when(day.getVoiceCredits()).thenReturn(new BigDecimal("1"));
        when(day.getRenderCredits()).thenReturn(new BigDecimal("2"));
        when(day.getLibraryCredits()).thenReturn(new BigDecimal("4"));
        when(day.getNewClips()).thenReturn(5L);
        when(day.getReusedClips()).thenReturn(3L);
        when(repository.findDailyVideoCost(any(), anyBoolean(), any(), any())).thenReturn(List.of(day));
        when(repository.countVideosWithCost(any(), anyBoolean(), any(), any())).thenReturn(2L);

        var response = new BakerDashboardServiceImpl(repository)
                .getVideoCosts(USER, DashboardScope.ALL, DAY, DAY.plusDays(1), 20);

        assertEquals(new BigDecimal("3.00"), response.totals().averageCredits());
        assertEquals(new BigDecimal("10"), response.totals().credits());
        assertEquals(5, response.totals().newClips());
        assertEquals(List.of(BigDecimal.ZERO, new BigDecimal("10")),
                response.points().stream().map(point -> point.credits()).toList());
    }

    @Test
    void saveRateIsHiddenBelowTheMinimumNumberOfViewers() {
        var repository = mock(BakerDashboardRepository.class);
        var enough = performance(10, 3);
        var tooFew = performance(9, 9);
        when(repository.findPerformance(any(), anyBoolean(), any(), any(), anyInt())).thenReturn(List.of(enough, tooFew));

        var items = new BakerDashboardServiceImpl(repository)
                .getPerformance(USER, DashboardScope.MINE, DAY, DAY, 20).items();

        assertEquals(new BigDecimal("30.0"), items.get(0).saveRate());
        assertNull(items.get(1).saveRate());
    }

    @Test
    void ratingDistributionAlwaysHasFiveScores() {
        var repository = mock(BakerDashboardRepository.class);
        var fours = mock(BakerDashboardRepository.ScoreTotal.class);
        when(fours.getScore()).thenReturn(4);
        when(fours.getTotal()).thenReturn(7L);
        when(repository.countRatingsByScore(any(), anyBoolean())).thenReturn(List.of(fours));

        RatingSummaryResponse response =
                new BakerDashboardServiceImpl(repository).getRatingSummary(USER, DashboardScope.ALL);

        assertEquals(List.of(0L, 0L, 0L, 7L, 0L),
                response.distribution().stream().map(RatingSummaryResponse.ScoreCount::count).toList());
    }

    @Test
    void contentGapCountsEveryLevelAndCustomersWithoutOne() {
        var repository = mock(BakerDashboardRepository.class);
        var beginners = level("BEGINNER", 3);
        var undeclared = level(null, 2);
        var hard = level("HARD", 1);
        when(repository.countCustomersBySkill()).thenReturn(Arrays.asList(beginners, undeclared));
        when(repository.countRecipesByDifficulty()).thenReturn(List.of(hard));

        var response = new BakerDashboardServiceImpl(repository).getContentGap();

        assertEquals(List.of(new KeyCount("BEGINNER", 3), new KeyCount("INTERMEDIATE", 0),
                new KeyCount("ADVANCED", 0), new KeyCount("UNKNOWN", 2)), response.customersBySkill());
        assertEquals(List.of(new KeyCount("EASY", 0), new KeyCount("MEDIUM", 0), new KeyCount("HARD", 1)),
                response.recipesByDifficulty());
    }

    private static AdminCustomerDashboardRepository.DailyActive active(LocalDate day, long customers) {
        var row = mock(AdminCustomerDashboardRepository.DailyActive.class);
        when(row.getActiveDate()).thenReturn(day);
        when(row.getCustomers()).thenReturn(customers);
        return row;
    }

    private static StaffDashboardRepository.RestockRow restock(String stock, String sold) {
        var row = mock(StaffDashboardRepository.RestockRow.class);
        when(row.getStock()).thenReturn(new BigDecimal(stock));
        when(row.getSoldQuantity()).thenReturn(new BigDecimal(sold));
        return row;
    }

    private static BakerDashboardRepository.PerformanceRow performance(long viewers, long savers) {
        var row = mock(BakerDashboardRepository.PerformanceRow.class);
        when(row.getViewers()).thenReturn(viewers);
        when(row.getSavers()).thenReturn(savers);
        when(row.getAverageRating()).thenReturn(BigDecimal.ZERO);
        return row;
    }

    private static BakerDashboardRepository.LevelTotal level(String level, long total) {
        var row = mock(BakerDashboardRepository.LevelTotal.class);
        when(row.getLevel()).thenReturn(level);
        when(row.getTotal()).thenReturn(total);
        return row;
    }
}
