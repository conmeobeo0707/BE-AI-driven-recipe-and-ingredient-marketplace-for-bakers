package com.manhnv.capstonebakerai.report.enums;

public enum OrderStep {
    /** PENDING to CONFIRMED: waiting for the shop. */
    CONFIRM,
    /** CONFIRMED to SHIPPING: packing, then waiting for the carrier to pick up. */
    PREPARE,
    /** SHIPPING to DELIVERED: in the carrier's hands. */
    DELIVERY
}
