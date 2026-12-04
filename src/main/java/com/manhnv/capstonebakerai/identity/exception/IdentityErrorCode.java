package com.manhnv.capstonebakerai.identity.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum IdentityErrorCode implements ErrorCode {
    EMAIL_ALREADY_EXISTS("Email is already registered", HttpStatus.CONFLICT),
    INVALID_VERIFICATION_CODE("Verification code is invalid or expired", HttpStatus.BAD_REQUEST),
    VERIFICATION_EMAIL_DELIVERY_FAILED("Verification email could not be sent", HttpStatus.BAD_GATEWAY),
    INVALID_CREDENTIALS("Invalid email or password", HttpStatus.UNAUTHORIZED),
    INVALID_REFRESH_TOKEN("Refresh token is invalid or expired", HttpStatus.UNAUTHORIZED),
    INVALID_AUTH_REQUEST("Authentication request header is missing", HttpStatus.FORBIDDEN),
    RATE_LIMIT_EXCEEDED("Too many requests. Please try again later.", HttpStatus.TOO_MANY_REQUESTS),
    EMAIL_NOT_VERIFIED("Email has not been verified", HttpStatus.FORBIDDEN),
    ACCOUNT_DISABLED("Account is disabled", HttpStatus.FORBIDDEN),
    INVALID_PASSWORD_RESET_CODE("Password reset code is invalid or expired", HttpStatus.BAD_REQUEST),
    PASSWORD_TOO_LONG("Password is too long, it must not exceed 72 bytes",
            HttpStatus.BAD_REQUEST);

    private final String message;
    private final HttpStatus httpStatus;
}
