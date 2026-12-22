package com.manhnv.capstonebakerai.report.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum ReportErrorCode implements ErrorCode {
    /** Sent with {@code data.maxDays} or {@code data.maxMonths}, the longest range allowed. */
    DATE_RANGE_TOO_LONG("Date range is too long", HttpStatus.BAD_REQUEST),
    ;

    private final String message;
    private final HttpStatus httpStatus;
}
