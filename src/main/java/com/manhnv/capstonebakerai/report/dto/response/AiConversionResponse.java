package com.manhnv.capstonebakerai.report.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AiConversionResponse(
        LocalDate from,
        LocalDate to,
        long windowDays,
        long aiCustomers,
        long purchasedCustomers,
        BigDecimal conversionRate      // percent, null when no AI use is old enough to judge
) {
}
