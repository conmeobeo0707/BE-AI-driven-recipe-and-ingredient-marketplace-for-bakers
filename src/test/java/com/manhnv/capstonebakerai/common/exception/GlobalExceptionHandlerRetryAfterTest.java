package com.manhnv.capstonebakerai.common.exception;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerRetryAfterTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void retryLaterExceptionSetsRetryAfterHeader() {
        ResponseEntity<ApiResponse<Object>> response = handler.handleAppException(
                new RetryLaterException(RecipeVideoExtractionErrorCode.EXTRACTION_BUSY, Duration.ofMinutes(2)));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("120");
    }

    @Test
    void plainAppExceptionHasNoRetryAfterHeader() {
        ResponseEntity<ApiResponse<Object>> response = handler.handleAppException(
                new AppException(RecipeVideoExtractionErrorCode.MEDIA_NOT_FOUND));

        assertThat(response.getHeaders().containsHeader(HttpHeaders.RETRY_AFTER)).isFalse();
    }
}
