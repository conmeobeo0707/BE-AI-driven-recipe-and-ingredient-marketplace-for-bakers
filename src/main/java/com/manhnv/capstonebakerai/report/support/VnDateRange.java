package com.manhnv.capstonebakerai.report.support;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.order.exception.OrderErrorCode;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * A range of Vietnamese calendar days, both ends included. Timestamps in the database are UTC,
 * so queries filter with {@link #startUtc()} (included) and {@link #endUtc()} (excluded).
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
        LocalDate end = to != null ? to : LocalDate.now(VN);
        LocalDate start = from != null ? from : end.minusDays(DashboardThresholds.DEFAULT_RANGE_DAYS - 1L);
        return new VnDateRange(start, end);
    }

    public LocalDateTime startUtc() {
        return startOfDayUtc(from);
    }

    public LocalDateTime endUtc() {
        return startOfDayUtc(to.plusDays(1));
    }

    private static LocalDateTime startOfDayUtc(LocalDate day) {
        return day.atStartOfDay(VN).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
