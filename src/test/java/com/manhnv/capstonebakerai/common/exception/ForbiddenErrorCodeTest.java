package com.manhnv.capstonebakerai.common.exception;

import com.manhnv.capstonebakerai.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** A caller without the role gets 403 with code FORBIDDEN, whether the URL rules or @PreAuthorize refuse it. */
class ForbiddenErrorCodeTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    // UTCID01
    @Test
    void handleAccessDenied_preAuthorizeRefuses_shouldReturnForbiddenCode() {
        ResponseEntity<ApiResponse<Object>> response = new GlobalExceptionHandler()
                .handleAccessDenied(new AccessDeniedException("Access Denied"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().getCode()).isEqualTo("FORBIDDEN");
        assertThat(response.getBody().getMessage()).isEqualTo(CommonErrorCode.FORBIDDEN.getMessage());
    }

    // UTCID02
    @Test
    void securityHandler_urlRuleRefuses_shouldWriteForbiddenCode() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new SecurityExceptionHandler(objectMapper)
                .handle(new MockHttpServletRequest(), response, new AccessDeniedException("Access Denied"));

        assertThat(response.getStatus()).isEqualTo(403);
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.path("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(body.path("success").asBoolean()).isFalse();
    }
}
