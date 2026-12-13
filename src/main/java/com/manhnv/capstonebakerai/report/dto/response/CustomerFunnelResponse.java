package com.manhnv.capstonebakerai.report.dto.response;

import com.manhnv.capstonebakerai.report.enums.CustomerFunnelStep;

import java.time.LocalDate;
import java.util.List;

public record CustomerFunnelResponse(LocalDate from, LocalDate to, List<Step> steps) {
    public record Step(CustomerFunnelStep key, long count) {
    }
}
