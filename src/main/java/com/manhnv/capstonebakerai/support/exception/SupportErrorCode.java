package com.manhnv.capstonebakerai.support.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum SupportErrorCode implements ErrorCode {
    SUPPORT_REQUEST_NOT_FOUND("Support request not found", HttpStatus.NOT_FOUND),
    REFUND_NOT_ALLOWED("Order is not eligible for refund", HttpStatus.CONFLICT),
    INVALID_REQUEST_STATE("Invalid support request state", HttpStatus.CONFLICT),
    NOT_CLAIMED_BY_YOU("Request is claimed by another manager", HttpStatus.FORBIDDEN),
    ;

    private final String message;
    private final HttpStatus httpStatus;
}