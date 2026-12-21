package com.manhnv.capstonebakerai.common.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum CommonErrorCode implements ErrorCode {
    UNAUTHENTICATED("No authentication user", HttpStatus.UNAUTHORIZED),
    INVALID_REQUEST("Invalid request", HttpStatus.BAD_REQUEST),
    FORBIDDEN("You do not have permission to perform this action", HttpStatus.FORBIDDEN),
    ;

    private final String message;
    private final HttpStatus httpStatus;
}
