package com.manhnv.capstonebakerai.report.dto.response;

import com.manhnv.capstonebakerai.report.enums.StaffWorkKey;
import com.manhnv.capstonebakerai.report.enums.WorkScope;

import java.util.List;

public record StaffWorkQueueResponse(List<Item> items) {
    public record Item(StaffWorkKey key, WorkScope scope, long count) {
    }
}
