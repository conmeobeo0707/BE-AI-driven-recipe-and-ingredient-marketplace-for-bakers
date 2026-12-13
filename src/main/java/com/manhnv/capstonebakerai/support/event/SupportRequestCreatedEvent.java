package com.manhnv.capstonebakerai.support.event;

import java.util.UUID;

public record SupportRequestCreatedEvent(UUID requestId, String orderCode) {
}
