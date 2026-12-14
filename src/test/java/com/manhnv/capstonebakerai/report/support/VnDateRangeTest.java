package com.manhnv.capstonebakerai.report.support;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VnDateRangeTest {

    @Test
    void boundsAreVietnameseMidnightsInUtc() {
        VnDateRange range = VnDateRange.of(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertEquals(LocalDateTime.of(2026, 11, 30, 17, 0), range.startUtc());
        assertEquals(LocalDateTime.of(2026, 12, 31, 17, 0), range.endUtc());
    }

    @Test
    void missingStartGivesTheDefaultNumberOfDaysIncludingTheEnd() {
        VnDateRange range = VnDateRange.of(null, LocalDate.of(2026, 12, 30));

        assertEquals(LocalDate.of(2026, 12, 1), range.from());
        assertEquals(DashboardThresholds.DEFAULT_RANGE_DAYS, range.from().datesUntil(range.to().plusDays(1)).count());
    }

    @Test
    void seriesLongerThanTheLimitIsRejected() {
        LocalDate end = LocalDate.of(2026, 12, 31);
        LocalDate longest = end.minusDays(DashboardThresholds.MAX_SERIES_DAYS - 1L);

        assertEquals(DashboardThresholds.MAX_SERIES_DAYS, VnDateRange.ofSeries(longest, end).days().count());
        assertThrows(AppException.class, () -> VnDateRange.ofSeries(longest.minusDays(1), end));
    }

    @Test
    void startAfterEndIsRejected() {
        LocalDate day = LocalDate.of(2026, 12, 1);

        assertThrows(AppException.class, () -> VnDateRange.of(day.plusDays(1), day));
    }
}
