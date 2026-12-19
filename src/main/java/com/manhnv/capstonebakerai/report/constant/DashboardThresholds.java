package com.manhnv.capstonebakerai.report.constant;

import java.math.BigDecimal;
import java.time.Duration;

/** Every limit and time window used by the role dashboards. Queries receive them as parameters. */
public final class DashboardThresholds {

    private DashboardThresholds() {
    }

    // Shared
    public static final int DEFAULT_RANGE_DAYS = 30;
    public static final int MAX_SERIES_DAYS = 366;

    // BAKER_STAFF
    public static final Duration STALE_DRAFT_AGE = Duration.ofDays(7);
    public static final int MIN_VIEWERS_FOR_SAVE_RATE = 10;
    public static final int RECIPE_PERFORMANCE_MAX_LIMIT = 50;
    public static final int VIDEO_COST_MAX_LIMIT = 100;
    public static final BigDecimal LOW_RATING_SCORE = new BigDecimal("3.5");
    public static final int MIN_RATINGS_FOR_LOW_RATING = 3;
    public static final int LOW_RATED_LIMIT = 20;
    public static final Duration CONTENT_GAP_WINDOW = Duration.ofDays(90);

    // STAFF
    public static final int EXPIRY_URGENT_DAYS = 7;
    public static final int EXPIRY_SOON_DAYS = 14;
    public static final int EXPIRY_WATCH_DAYS = 30;
    public static final int RESTOCK_DAYS_LEFT = 7;
    public static final int DAILY_SALES_WINDOW_DAYS = 30;
    public static final int RESTOCK_MAX_LIMIT = 50;
    public static final int ORDER_FLOW_RANGE_DAYS = 14;

    // MANAGER
    public static final int SLOW_ITEM_DAYS = 30;
    public static final int STOCK_EXPIRING_DAYS = 30;
    public static final int SLOW_ITEM_LIMIT = 20;
    public static final int TOP_PRODUCT_MAX_LIMIT = 50;
    public static final int CASH_FLOW_RANGE_MONTHS = 6;
    public static final int CASH_FLOW_MAX_MONTHS = 36;

    // ADMIN
    public static final Duration AI_CONVERSION_WINDOW = Duration.ofDays(7);
}
