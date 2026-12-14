package com.manhnv.capstonebakerai.report.dto.response;

import com.manhnv.capstonebakerai.report.enums.OrderStep;

import java.time.LocalDate;
import java.util.List;

public record ProcessingTimeResponse(LocalDate from, LocalDate to, List<Step> steps) {
    /** medianMinutes is null when no order finished the step in the range. */
    public record Step(OrderStep key, Long medianMinutes, long orderCount) {
    }
}
