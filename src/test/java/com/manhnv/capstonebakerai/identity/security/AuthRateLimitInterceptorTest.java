package com.manhnv.capstonebakerai.identity.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test cases for AuthRateLimitInterceptor.preHandle (per-IP limit on auth endpoints).
 * UTCID numbers match sheet "AuthRateLimitInterceptor" in Report5_Unit Test.
 */
public class AuthRateLimitInterceptorTest {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String REFRESH = "/api/v1/auth/refresh";
    private static final String IP_A = "203.0.113.10";
    private static final String IP_B = "203.0.113.20";

    private AuthRateLimitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        // Real limiter and JSON mapper: the buckets and the 429 body are what is under test.
        interceptor = new AuthRateLimitInterceptor(new AuthRateLimiter(), JsonMapper.builder().build());
    }

    private boolean allowed(String method, String uri, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(ip);
        return interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
    }

    private void exhaust(String uri, String ip, int times) throws Exception {
        for (int request = 1; request <= times; request++) {
            assertThat(allowed("POST", uri, ip)).as("request %d", request).isTrue();
        }
    }

    private static void assertTooManyRequests(MockHttpServletResponse response, int maxRetryAfterSeconds) throws Exception {
        assertThat(response.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        assertThat(Long.parseLong(response.getHeader("Retry-After"))).isBetween(1L, (long) maxRetryAfterSeconds);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString(StandardCharsets.UTF_8))
                .contains("\"success\":false")
                .contains("\"code\":\"RATE_LIMIT_EXCEEDED\"")
                .contains("Too many requests. Please try again later.");
    }

    // UTCID01
    @Test
    void preHandle_firstLoginRequest_shouldAllow() throws Exception {
        assertThat(allowed("POST", LOGIN, IP_A)).isTrue();
    }

    // UTCID02
    @Test
    void preHandle_getRequestOnLimitedPath_shouldNeverBeLimited() throws Exception {
        for (int request = 1; request <= 15; request++) {
            assertThat(allowed("GET", LOGIN, IP_A)).isTrue();
        }
        assertThat(allowed("POST", LOGIN, IP_A)).isTrue();
    }

    // UTCID03
    @Test
    void preHandle_pathWithoutPolicy_shouldNeverBeLimited() throws Exception {
        for (int request = 1; request <= 50; request++) {
            assertThat(allowed("POST", "/api/v1/recipes", IP_A)).isTrue();
        }
    }

    // UTCID04
    @Test
    void preHandle_10thLoginRequestIn5Minutes_shouldAllow() throws Exception {
        exhaust(LOGIN, IP_A, 9);

        assertThat(allowed("POST", LOGIN, IP_A)).isTrue();
    }

    // UTCID05
    @Test
    void preHandle_11thLoginRequestIn5Minutes_shouldReturn429() throws Exception {
        exhaust(LOGIN, IP_A, 10);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", LOGIN);
        request.setRemoteAddr(IP_A);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertTooManyRequests(response, 300);
    }

    // UTCID06
    @Test
    void preHandle_otherIpAfterFirstIpIsLimited_shouldAllow() throws Exception {
        exhaust(LOGIN, IP_A, 10);
        assertThat(allowed("POST", LOGIN, IP_A)).isFalse();

        assertThat(allowed("POST", LOGIN, IP_B)).isTrue();
    }

    // UTCID07
    @Test
    void preHandle_otherEndpointAfterLoginIsLimited_shouldAllow() throws Exception {
        exhaust(LOGIN, IP_A, 10);
        assertThat(allowed("POST", LOGIN, IP_A)).isFalse();

        assertThat(allowed("POST", REGISTER, IP_A)).isTrue();
    }

    // UTCID08
    @Test
    void preHandle_6thRegisterRequestInOneHour_shouldReturn429() throws Exception {
        exhaust(REGISTER, IP_A, 5);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", REGISTER);
        request.setRemoteAddr(IP_A);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertTooManyRequests(response, 3600);
    }

    // UTCID09
    @Test
    void preHandle_31stRefreshRequestInOneMinute_shouldReturn429() throws Exception {
        exhaust(REFRESH, IP_A, 30);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", REFRESH);
        request.setRemoteAddr(IP_A);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertTooManyRequests(response, 60);
    }
}
