package com.manhnv.capstonebakerai.videoextraction.enums;

public enum QualityWarningType {
    /** The video's total differs from what its steps add up to. */
    MISMATCH,
    /** The total and the steps use units that cannot be converted into each other. */
    UNIT_MISMATCH,
    /** The video does not give the value. */
    MISSING,
    /** The AI estimated the value. */
    ESTIMATED
}
