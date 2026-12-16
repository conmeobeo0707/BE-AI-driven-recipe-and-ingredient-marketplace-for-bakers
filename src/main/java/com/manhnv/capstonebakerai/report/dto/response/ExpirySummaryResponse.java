package com.manhnv.capstonebakerai.report.dto.response;

import java.util.List;

/** Numbers of lots, never quantities: products are measured in different units. */
public record ExpirySummaryResponse(
        long expiredWithoutDisposal,
        long expiredPendingDisposal,
        List<Bucket> upcoming
) {
    /** Lots expiring in fromDay to toDay days from today, both included. */
    public record Bucket(int fromDay, int toDay, long lotCount) {
    }
}
