package com.manhnv.capstonebakerai.support.event;

import com.manhnv.capstonebakerai.support.enums.RequestStatus;

import java.util.UUID;

public record SupportRequestResolvedEvent(
        UUID customerUserId,
        UUID orderId,
        String orderCode,
        RequestStatus status
) {
}
