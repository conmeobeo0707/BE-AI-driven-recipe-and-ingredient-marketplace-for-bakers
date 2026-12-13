package com.manhnv.capstonebakerai.report.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum StaffWorkKey {
    ORDER_CONFIRM(WorkScope.SHARED),
    ORDER_SHIP(WorkScope.SHARED),
    SHIPMENT_ISSUE(WorkScope.SHARED),
    QUOTE_CLAIM(WorkScope.SHARED),
    QUOTE_HANDLE(WorkScope.MINE),
    STOCKTAKE_COUNT(WorkScope.MINE),
    DISPOSAL_START(WorkScope.SHARED),
    DISPOSAL_FINISH(WorkScope.MINE),
    STOCK_IN_COMPLETE(WorkScope.SHARED);

    private final WorkScope scope;
}
