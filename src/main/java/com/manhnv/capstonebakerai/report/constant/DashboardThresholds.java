package com.manhnv.capstonebakerai.report.constant;

import java.time.Duration;

/** Every limit and time window used by the role dashboards. Queries receive them as parameters. */
public final class DashboardThresholds {

    private DashboardThresholds() {
    }

    // Shared
    public static final int DEFAULT_RANGE_DAYS = 30;

    // BAKER_STAFF
    public static final Duration STALE_DRAFT_AGE = Duration.ofDays(7);

    // MANAGER
    public static final int SLOW_ITEM_DAYS = 30;
    public static final int STOCK_EXPIRING_DAYS = 30;
    public static final int SLOW_ITEM_LIMIT = 20;
    public static final int TOP_PRODUCT_MAX_LIMIT = 50;
}
