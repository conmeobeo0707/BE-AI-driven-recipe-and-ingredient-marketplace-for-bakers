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
    VALIDATION_FAILED("Request validation failed", HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST("Request body, parameter or content type is invalid", HttpStatus.BAD_REQUEST),
    INVALID_PAGE_REQUEST("Page must be non-negative and page size must be at least 1", HttpStatus.BAD_REQUEST),
    IMPORT_VALIDATION_FAILED("Import file contains invalid rows", HttpStatus.BAD_REQUEST),
    ENDPOINT_NOT_FOUND("Endpoint not found", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED("HTTP method is not supported for this endpoint", HttpStatus.METHOD_NOT_ALLOWED),
    CONCURRENT_MODIFICATION("Data was modified by another request. Please reload and retry.", HttpStatus.CONFLICT),
    DATA_CONFLICT("Data conflicts with an existing record. Please reload and retry.", HttpStatus.CONFLICT),
    UPLOAD_TOO_LARGE("Uploaded file or request exceeds the allowed size", HttpStatus.CONTENT_TOO_LARGE),
    INTERNAL_ERROR("Something went wrong.", HttpStatus.INTERNAL_SERVER_ERROR),
    ;

    private final String message;
    private final HttpStatus httpStatus;
}
