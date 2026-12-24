package com.manhnv.capstonebakerai.report.enums;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiErrorGroupTest {

    @ParameterizedTest
    @CsvSource({
            "AI_QUOTA_EXCEEDED, CAPACITY",
            "EXTRACTION_BUSY, CAPACITY",
            "AI_TIMEOUT, SYSTEM",
            "EXTRACTION_FAILED, SYSTEM",
            "NOT_A_RECIPE, INPUT",
            "AI_REFUSED, INPUT",
            "VIDEO_TOO_LARGE, INPUT",
            "VIDEO_TOO_LONG, INPUT",
            "SOMETHING_NEW, UNKNOWN",
            ", UNKNOWN"
    })
    void groupsByCause(String code, AiErrorGroup expected) {
        assertEquals(expected, AiErrorGroup.of(code));
    }
}
