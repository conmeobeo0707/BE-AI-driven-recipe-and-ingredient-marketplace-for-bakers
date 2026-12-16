package com.manhnv.capstonebakerai.report.dto.response;

import java.time.LocalDate;
import java.util.List;

public record CustomerActivityResponse(LocalDate from, LocalDate to, Totals totals, List<Point> points) {
    /** activeCustomers counts each customer once over the whole range, so it is not the sum of the days. */
    public record Totals(long newCustomers, long newVerifiedCustomers, long activeCustomers) {
    }

    public record Point(LocalDate date, long newCustomers, long activeCustomers) {
    }
}
