package com.manhnv.capstonebakerai.report.dto.response;

import com.manhnv.capstonebakerai.loyalty.enums.AiFeature;
import com.manhnv.capstonebakerai.report.enums.AiErrorGroup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AiReliabilityResponse(LocalDate from, LocalDate to, List<Feature> features) {
    public record Feature(
            AiFeature feature,
            long succeeded,
            long failed,
            BigDecimal successRate,    // percent, null when there was no finished use
            BigDecimal medianSeconds,  // null when not measured
            List<ErrorCount> errors
    ) {
    }

    public record ErrorCount(AiErrorGroup group, String code, long count) {
    }
}
