package com.manhnv.capstonebakerai.report.dto.response;

import java.time.LocalDate;
import java.util.List;

public record OrderFlowResponse(LocalDate from, LocalDate to, List<Point> points) {
    public record Point(LocalDate date, long incoming, long confirmed) {
    }
}
