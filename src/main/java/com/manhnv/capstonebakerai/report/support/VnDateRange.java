package com.manhnv.capstonebakerai.report.support;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.order.exception.OrderErrorCode;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.exception.ReportErrorCode;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.stream.Stream;

/**
 * A range of Vietnamese calendar days, both ends included. Queries filter from the start (included) to
 * the end (excluded): {@link #startUtc()}/{@link #endUtc()} for columns without a time zone, which hold UTC,
 * and {@link #startInstant()}/{@link #endInstant()} for columns with one.
 */
public record VnDateRange(LocalDate from, LocalDate to) {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    public VnDateRange {
        if (from.isAfter(to)) {
            throw new AppException(OrderErrorCode.INVALID_DATE_RANGE);
        }
    }

    /** A missing end is today; a missing start gives the default number of days. */
    public static VnDateRange of(LocalDate from, LocalDate to) {
        return of(from, to, DashboardThresholds.DEFAULT_RANGE_DAYS);
    }

    private static VnDateRange of(LocalDate from, LocalDate to, int defaultDays) {
        LocalDate end = to != null ? to : LocalDate.now(VN);
        LocalDate start = from != null ? from : end.minusDays(defaultDays - 1L);
        return new VnDateRange(start, end);
    }

    /** Same as {@link #of}, but rejects a range too long to return one point per day. */
    public static VnDateRange ofSeries(LocalDate from, LocalDate to) {
        return ofSeries(from, to, DashboardThresholds.DEFAULT_RANGE_DAYS);
    }

    public static VnDateRange ofSeries(LocalDate from, LocalDate to, int defaultDays) {
        VnDateRange range = of(from, to, defaultDays);
        if (ChronoUnit.DAYS.between(range.from(), range.to()) >= DashboardThresholds.MAX_SERIES_DAYS) {
            ReportErrorCode code = ReportErrorCode.DATE_RANGE_TOO_LONG;
            throw new AppException(code, code.getMessage(), Map.of("maxDays", DashboardThresholds.MAX_SERIES_DAYS));
        }
        return range;
    }

    public Stream<LocalDate> days() {
        return from.datesUntil(to.plusDays(1));
    }

    public Instant startInstant() {
        return from.atStartOfDay(VN).toInstant();
    }

    public Instant endInstant() {
        return to.plusDays(1).atStartOfDay(VN).toInstant();
    }

    public LocalDateTime startUtc() {
        return LocalDateTime.ofInstant(startInstant(), ZoneOffset.UTC);
    }

    public LocalDateTime endUtc() {
        return LocalDateTime.ofInstant(endInstant(), ZoneOffset.UTC);
    }
}
