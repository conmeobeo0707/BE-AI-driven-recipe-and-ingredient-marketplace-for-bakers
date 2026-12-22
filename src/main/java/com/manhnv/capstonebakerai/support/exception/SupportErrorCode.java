package com.manhnv.capstonebakerai.support.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum SupportErrorCode implements ErrorCode {
    SUPPORT_REQUEST_NOT_FOUND("Support request not found", HttpStatus.NOT_FOUND),
    REFUND_ORDER_STATUS_INVALID("Order status does not allow a refund", HttpStatus.CONFLICT),
    REFUND_ORDER_NOT_PAID("Order has not been paid", HttpStatus.CONFLICT),
    REFUND_ALREADY_REQUESTED("A refund has already been requested", HttpStatus.CONFLICT),
    COMPLAINT_ORDER_STATUS_INVALID("Order status does not allow this complaint", HttpStatus.CONFLICT),
    COMPLAINT_ALREADY_EXISTS("A complaint with this reason already exists", HttpStatus.CONFLICT),
    COMPLAINT_ITEMS_INVALID("Invalid complaint item or quantity", HttpStatus.CONFLICT),
    COMPLAINT_ITEMS_REQUIRED("Complaint items are required", HttpStatus.CONFLICT),
    COMPLAINT_EVIDENCE_REQUIRED("Complaint evidence is required", HttpStatus.CONFLICT),
    COMPLAINT_REPLACEMENT_NOT_ALLOWED("Missing items cannot be reported for replacement orders", HttpStatus.CONFLICT),
    COMPLAINT_REASON_INVALID("Invalid complaint reason", HttpStatus.CONFLICT),
    SUPPORT_REQUEST_NOT_PENDING("Support request is not pending", HttpStatus.CONFLICT),
    SUPPORT_REQUEST_NOT_IN_PROGRESS("Support request is not in progress", HttpStatus.CONFLICT),
    SUPPORT_REQUEST_TYPE_MISMATCH("Operation does not match the support request type", HttpStatus.CONFLICT),
    NOT_CLAIMED_BY_YOU("Request is claimed by another manager", HttpStatus.FORBIDDEN),
    FILE_REQUIRED("File is required", HttpStatus.BAD_REQUEST),
    FILE_TOO_LARGE("File is too large", HttpStatus.BAD_REQUEST),
    INVALID_FILE_TYPE("Only JPG, PNG, WEBP are allowed", HttpStatus.BAD_REQUEST),
    FILE_STORAGE_FAILED("Cannot upload file", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_FILE_URL("Invalid file url", HttpStatus.BAD_REQUEST)
    ;

    private final String message;
    private final HttpStatus httpStatus;
}
