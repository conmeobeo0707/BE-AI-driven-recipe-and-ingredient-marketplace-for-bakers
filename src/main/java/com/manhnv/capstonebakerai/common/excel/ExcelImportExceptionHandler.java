package com.manhnv.capstonebakerai.common.excel;

import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import com.manhnv.capstonebakerai.common.response.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

/**
 * Returns the per-row errors of a rejected Excel import (recipe or catalog). Ordered ahead of
 * {@code GlobalExceptionHandler} so its catch-all does not swallow the error list.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class ExcelImportExceptionHandler {

    @ExceptionHandler(ExcelImportValidationException.class)
    public ResponseEntity<ApiResponse<List<ImportError>>> handleExcelImportValidation(
            ExcelImportValidationException exception) {
        CommonErrorCode code = CommonErrorCode.IMPORT_VALIDATION_FAILED;
        return ResponseEntity.status(code.getHttpStatus())
                .body(ApiResponse.error(code.name(), exception.getMessage(), exception.getErrors()));
    }
}
