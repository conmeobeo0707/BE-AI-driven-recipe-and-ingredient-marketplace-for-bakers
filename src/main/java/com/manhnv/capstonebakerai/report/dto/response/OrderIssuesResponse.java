package com.manhnv.capstonebakerai.report.dto.response;

import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import com.manhnv.capstonebakerai.support.enums.RequestReason;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record OrderIssuesResponse(
        LocalDate from,
        LocalDate to,
        long createdOrders,
        long cancelled,
        long returned,
        BigDecimal failureRate,        // percent, null when no order was created
        BigDecimal returnedShippingFee,
        List<RequestGroup> requests
) {
    public record RequestGroup(
            RequestReason reason,
            ReplacementCause cause,    // only known once a replacement order was created
            long count,
            long open,
            BigDecimal medianHours     // null when none is resolved
    ) {
    }
}
