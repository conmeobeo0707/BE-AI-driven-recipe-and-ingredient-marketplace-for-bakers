package com.manhnv.capstonebakerai.common.exception;

import lombok.Getter;

import java.time.Duration;

@Getter
public class RetryLaterException extends AppException {
    private final Duration retryAfter;

    public RetryLaterException(ErrorCode errorCode, Duration retryAfter) {
        super(errorCode);
        this.retryAfter = retryAfter;
    }

    public long retryAfterSeconds() {
        return Math.max(1, retryAfter.toSeconds());
    }
}
