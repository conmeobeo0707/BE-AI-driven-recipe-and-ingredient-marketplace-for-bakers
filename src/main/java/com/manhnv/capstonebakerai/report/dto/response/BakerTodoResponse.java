package com.manhnv.capstonebakerai.report.dto.response;

import com.manhnv.capstonebakerai.report.enums.BakerTodoKey;

import java.util.List;

public record BakerTodoResponse(List<Item> items) {
    public record Item(BakerTodoKey key, long count) {
    }
}
