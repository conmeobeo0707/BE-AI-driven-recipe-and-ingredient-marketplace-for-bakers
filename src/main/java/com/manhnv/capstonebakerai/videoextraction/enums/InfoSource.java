package com.manhnv.capstonebakerai.videoextraction.enums;

/** Where one value of an extracted recipe comes from. */
public enum InfoSource {
    /** Said aloud, shown as text or seen in the video, with evidence. */
    STATED,
    /** Estimated by the AI, or claimed as stated without evidence. */
    ESTIMATED,
    /** Computed by the system from other values. */
    DERIVED,
    /** Not known. */
    MISSING
}
