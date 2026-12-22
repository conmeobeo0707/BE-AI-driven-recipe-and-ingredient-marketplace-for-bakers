package com.manhnv.capstonebakerai.common.exception;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.hibernate.query.SemanticException;
import jakarta.persistence.OptimisticLockException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Object>> handleAppException(AppException exception) {
        ErrorCode errorCode = exception.getErrorCode();

        ResponseEntity.BodyBuilder response = ResponseEntity.status(errorCode.getHttpStatus());
        if (exception instanceof RetryLaterException retryLater) {
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(retryLater.retryAfterSeconds()));
        }
        return response
                .body(ApiResponse.error(errorCode.getCode(), exception.getMessage(), exception.getData()));
    }

    // Many services throw `ResponseStatusException` directly (400/404/409/...) instead of the
    // custom `AppException`. Without this handler they fell through to `handleUncaught` below,
    // which always answers 500 "Something went wrong." regardless of the exception's real status —
    // turning every one of those into an opaque client-side 500.
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatusException(ResponseStatusException exception) {
        // The client only ever sees `getReason()` (a short, safe message) — if there's an
        // underlying cause (e.g. a wrapped call to an external API), log it so the real detail
        // (a provider's actual error body, a network failure, ...) isn't lost server-side too.
        if (exception.getCause() != null) {
            log.warn("ResponseStatusException {} {}", exception.getStatusCode(), exception.getReason(), exception.getCause());
        }
        return ResponseEntity.status(exception.getStatusCode())
                .body(ApiResponse.error(exception.getReason()));
    }

    /**
     * Answers VALIDATION_FAILED with every invalid field, so the client can mark each input.
     * {@code message} keeps the first field's default message for logs only.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handleValidationException(MethodArgumentNotValidException exception) {
        List<ObjectError> errors = exception.getBindingResult().getAllErrors();
        List<Map<String, String>> fields = errors.stream()
                .map(GlobalExceptionHandler::toFieldViolation)
                .toList();
        String message = errors.isEmpty() || errors.getFirst().getDefaultMessage() == null
                ? CommonErrorCode.VALIDATION_FAILED.getMessage()
                : errors.getFirst().getDefaultMessage();
        return error(CommonErrorCode.VALIDATION_FAILED, message, fields);
    }

    private static Map<String, String> toFieldViolation(ObjectError error) {
        Map<String, String> violation = new LinkedHashMap<>();
        violation.put("field", error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName());
        if (error.getCode() != null) {
            violation.put("constraint", error.getCode());
        }
        return violation;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnreadableMessage(HttpMessageNotReadableException exception) {
        return error(CommonErrorCode.MALFORMED_REQUEST, "Request body is invalid or contains an unsupported value");
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ApiResponse<Object>> handleOptimisticLock(Exception exception) {
        return error(CommonErrorCode.CONCURRENT_MODIFICATION);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ApiResponse<Object>> handleInvalidRequestParameter(Exception exception) {
        return error(CommonErrorCode.MALFORMED_REQUEST, "A request parameter is missing or has an invalid value");
    }

    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    public ResponseEntity<ApiResponse<Object>> handleConstraintViolation(Exception exception) {
        return error(CommonErrorCode.MALFORMED_REQUEST, "Request validation failed");
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ApiResponse<Object>> handleInvalidSortProperty(PropertyReferenceException exception) {
        return error(CommonErrorCode.MALFORMED_REQUEST, "Invalid sort property: " + exception.getPropertyName());
    }

    @ExceptionHandler(InvalidDataAccessApiUsageException.class)
    public ResponseEntity<ApiResponse<Object>> handleInvalidDataAccessApiUsage(InvalidDataAccessApiUsageException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof PropertyReferenceException propertyReference) {
                return handleInvalidSortProperty(propertyReference);
            }
            if (cause instanceof SemanticException) {
                return error(CommonErrorCode.MALFORMED_REQUEST, "Invalid sort property");
            }
        }
        return handleUncaught(exception);
    }

    /**
     * A unique constraint lost to a concurrent insert (same SKU, voucher code, category name...)
     * is a conflict the user can resolve by reloading. Any other integrity violation (not-null,
     * foreign key, check) is a server bug and stays a 500.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && violation.getKind() == org.hibernate.exception.ConstraintViolationException.ConstraintKind.UNIQUE) {
                log.warn("Unique constraint violated: {}", violation.getConstraintName());
                return error(CommonErrorCode.DATA_CONFLICT);
            }
        }
        return handleUncaught(exception);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleNoResourceFound(NoResourceFoundException exception) {
        return error(CommonErrorCode.ENDPOINT_NOT_FOUND);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException exception) {
        return error(CommonErrorCode.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Object>> handleAccessDenied(AccessDeniedException exception) {
        return error(CommonErrorCode.FORBIDDEN);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleUncaught(Exception exception) {
        log.error("Uncaught exception", exception);
        return error(CommonErrorCode.INTERNAL_ERROR);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Object>> handleUploadSize(MaxUploadSizeExceededException exception) {
        return error(CommonErrorCode.UPLOAD_TOO_LARGE);
    }

    @ExceptionHandler({
            MissingServletRequestPartException.class,
            MultipartException.class
    })
    public ResponseEntity<ApiResponse<Object>> handleInvalidMultipart(Exception exception) {
        return error(CommonErrorCode.MALFORMED_REQUEST, "Multipart request is invalid or a required file is missing");
    }

    // Keeps 415 as the HTTP status; the code is the shared MALFORMED_REQUEST.
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException exception) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, CommonErrorCode.MALFORMED_REQUEST,
                "Request Content-Type is not supported", null);
    }

    private static ResponseEntity<ApiResponse<Object>> error(ErrorCode code) {
        return error(code, code.getMessage());
    }

    private static ResponseEntity<ApiResponse<Object>> error(ErrorCode code, String message) {
        return error(code, message, null);
    }

    private static ResponseEntity<ApiResponse<Object>> error(ErrorCode code, String message, Object data) {
        return error(code.getHttpStatus(), code, message, data);
    }

    private static ResponseEntity<ApiResponse<Object>> error(HttpStatusCode status, ErrorCode code,
                                                             String message, Object data) {
        return ResponseEntity.status(status).body(ApiResponse.error(code.getCode(), message, data));
    }
}
