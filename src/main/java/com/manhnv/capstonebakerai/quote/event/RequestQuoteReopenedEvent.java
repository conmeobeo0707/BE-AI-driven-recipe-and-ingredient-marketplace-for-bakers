package com.manhnv.capstonebakerai.quote.event;

import java.util.UUID;

/** The order created from a quote was cancelled, so the quote went back to IN_PROGRESS. */
public record RequestQuoteReopenedEvent(
        UUID requestQuoteId,
        UUID customerUserId,
        UUID handledBy,
        boolean orderCancelledByCustomer
) {
}
