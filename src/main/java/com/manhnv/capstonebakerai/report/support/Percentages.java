package com.manhnv.capstonebakerai.report.support;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Percentages {

    private Percentages() {
    }

    /** Percentage with one decimal, or null when there is nothing to compare with. */
    public static BigDecimal of(long part, long total) {
        return of(BigDecimal.valueOf(part), BigDecimal.valueOf(total));
    }

    public static BigDecimal of(BigDecimal part, BigDecimal total) {
        if (total.signum() == 0) {
            return null;
        }
        return part.movePointRight(2).divide(total, 1, RoundingMode.HALF_UP);
    }
}
