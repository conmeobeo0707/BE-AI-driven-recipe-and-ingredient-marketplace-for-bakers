package com.manhnv.capstonebakerai.common.exception;

import com.manhnv.capstonebakerai.common.helper.PageRequests;
import com.manhnv.capstonebakerai.common.response.ApiResponse;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every shared handler answers with a code from {@link CommonErrorCode}. */
class CommonErrorCodeHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @SuppressWarnings("unused")
    private void target(Object body) {
    }

    // UTCID01
    @Test
    void handleValidation_twoInvalidFields_shouldListBothWithConstraint() throws Exception {
        BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "request");
        result.addError(new FieldError("request", "receiverName", null, false,
                new String[]{"NotBlank.request.receiverName", "NotBlank"}, null, "must not be blank"));
        result.addError(new FieldError("request", "receiverPhone", null, false,
                new String[]{"Pattern.request.receiverPhone", "Pattern"}, null, "invalid phone"));
        MethodParameter parameter = new MethodParameter(
                getClass().getDeclaredMethod("target", Object.class), 0);

        ResponseEntity<ApiResponse<Object>> response =
                handler.handleValidationException(new MethodArgumentNotValidException(parameter, result));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getCode()).isEqualTo("VALIDATION_FAILED");
        assertThat(response.getBody().getMessage()).isEqualTo("must not be blank");
        assertThat(response.getBody().getData()).isEqualTo(List.of(
                Map.of("field", "receiverName", "constraint", "NotBlank"),
                Map.of("field", "receiverPhone", "constraint", "Pattern")));
    }

    // UTCID02
    @Test
    void pageRequests_negativePageOrZeroSize_shouldThrowInvalidPageRequest() {
        assertThatThrownBy(() -> PageRequests.of(-1, 20, Sort.unsorted()))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(CommonErrorCode.INVALID_PAGE_REQUEST);
        assertThatThrownBy(() -> PageRequests.of(0, 0, Sort.unsorted()))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(CommonErrorCode.INVALID_PAGE_REQUEST);
        assertThat(PageRequests.of(0, 1, Sort.unsorted()).getPageSize()).isEqualTo(1);
    }

    // UTCID03
    @Test
    void handleDataIntegrity_uniqueViolation_shouldReturnDataConflict() {
        var cause = new ConstraintViolationException("duplicate key", new SQLException("23505"), "insert",
                ConstraintViolationException.ConstraintKind.UNIQUE, "uk_products_sku");

        ResponseEntity<ApiResponse<Object>> response =
                handler.handleDataIntegrityViolation(new DataIntegrityViolationException("dup", cause));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getCode()).isEqualTo("DATA_CONFLICT");
    }

    // UTCID04
    @Test
    void handleDataIntegrity_notNullViolation_shouldStayInternalError() {
        var cause = new ConstraintViolationException("null value", new SQLException("23502"), "insert",
                ConstraintViolationException.ConstraintKind.NOT_NULL, "products_name");

        ResponseEntity<ApiResponse<Object>> response =
                handler.handleDataIntegrityViolation(new DataIntegrityViolationException("null", cause));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getCode()).isEqualTo("INTERNAL_ERROR");
    }

    // UTCID05
    @Test
    void sharedHandlers_shouldEachReturnTheirCode() {
        assertThat(handler.handleUncaught(new IllegalStateException("boom")).getBody().getCode())
                .isEqualTo("INTERNAL_ERROR");
        assertThat(handler.handleOptimisticLock(new OptimisticLockingFailureException("stale")).getBody().getCode())
                .isEqualTo("CONCURRENT_MODIFICATION");

        ResponseEntity<ApiResponse<Object>> upload = handler.handleUploadSize(new MaxUploadSizeExceededException(1));
        assertThat(upload.getStatusCode().value()).isEqualTo(413);
        assertThat(upload.getBody().getCode()).isEqualTo("UPLOAD_TOO_LARGE");

        ResponseEntity<ApiResponse<Object>> method =
                handler.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("PUT"));
        assertThat(method.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(method.getBody().getCode()).isEqualTo("METHOD_NOT_ALLOWED");
    }
}
