package com.manhnv.capstonebakerai.report.controller;

import com.manhnv.capstonebakerai.common.exception.GlobalExceptionHandler;
import com.manhnv.capstonebakerai.common.exception.SecurityExceptionHandler;
import com.manhnv.capstonebakerai.identity.config.SecurityConfig;
import com.manhnv.capstonebakerai.report.service.AdminAiDashboardService;
import com.manhnv.capstonebakerai.report.service.AdminCustomerDashboardService;
import com.manhnv.capstonebakerai.report.service.BakerDashboardService;
import com.manhnv.capstonebakerai.report.service.ManagerDashboardService;
import com.manhnv.capstonebakerai.report.service.StaffDashboardService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the real controllers behind the real security rules. */
class DashboardAuthorizationTest {

    private static final List<String> ROLES = List.of("ADMIN", "MANAGER", "STAFF", "BAKER_STAFF", "CUSTOMER");

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context, "app.cors.allowed-origin=http://localhost:5173");
        context.register(MvcConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @AfterEach
    void closeContext() {
        context.close();
    }

    @Test
    void adminAiReports() throws Exception {
        assertAllowedOnly("/api/v1/admin/dashboard/ai-usage", Set.of("ADMIN"));
        assertAllowedOnly("/api/v1/admin/dashboard/ai-reliability", Set.of("ADMIN"));
        assertAllowedOnly("/api/v1/admin/dashboard/ai-conversion", Set.of("ADMIN"));
        assertAllowedOnly("/api/v1/admin/dashboard/recommendation-performance", Set.of("ADMIN"));
    }

    @Test
    void adminCustomerReports() throws Exception {
        assertAllowedOnly("/api/v1/admin/dashboard/customer-funnel", Set.of("ADMIN"));
        assertAllowedOnly("/api/v1/admin/dashboard/customer-activity", Set.of("ADMIN"));
    }

    @Test
    void staffDashboard() throws Exception {
        assertAllowedOnly("/api/v1/staff/dashboard/work-queue", Set.of("STAFF", "MANAGER"));
        assertAllowedOnly("/api/v1/staff/dashboard/expiry-summary", Set.of("STAFF", "MANAGER"));
        assertAllowedOnly("/api/v1/staff/dashboard/restock-list", Set.of("STAFF", "MANAGER"));
        assertAllowedOnly("/api/v1/staff/dashboard/order-flow", Set.of("STAFF", "MANAGER"));
        assertAllowedOnly("/api/v1/staff/dashboard/processing-time", Set.of("STAFF", "MANAGER"));
    }

    @Test
    void managerReports() throws Exception {
        assertAllowedOnly("/api/v1/staff/reports/top-products", Set.of("MANAGER"));
        assertAllowedOnly("/api/v1/staff/reports/inventory-health", Set.of("MANAGER"));
        assertAllowedOnly("/api/v1/staff/reports/discounts", Set.of("MANAGER"));
        assertAllowedOnly("/api/v1/staff/reports/order-issues", Set.of("MANAGER"));
        assertAllowedOnly("/api/v1/staff/reports/cash-flow", Set.of("MANAGER"));
    }

    @Test
    void bakerDashboard() throws Exception {
        for (String api : List.of("todo", "engagement", "recipe-performance", "rating-summary", "content-gap", "video-costs")) {
            assertAllowedOnly("/api/v1/recipes/dashboard/" + api, Set.of("ADMIN", "MANAGER", "BAKER_STAFF"));
        }
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        for (String path : List.of(
                "/api/v1/staff/reports/top-products?limit=0",
                "/api/v1/staff/reports/top-products?limit=51",
                "/api/v1/staff/reports/top-products?from=01-12-2026",
                "/api/v1/staff/dashboard/restock-list?limit=51",
                "/api/v1/staff/reports/cash-flow?from=2026-12-01",
                "/api/v1/recipes/dashboard/recipe-performance?limit=0",
                "/api/v1/recipes/dashboard/video-costs?limit=101",
                "/api/v1/recipes/dashboard/todo?scope=OTHER")) {
            assertStatus(path, "MANAGER", 400);
        }
    }

    private void assertAllowedOnly(String path, Set<String> allowed) throws Exception {
        for (String role : ROLES) {
            assertStatus(path, role, allowed.contains(role) ? 200 : 403);
        }
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    private void assertStatus(String path, String role, int expected) throws Exception {
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
                .andExpect(status().is(expected));
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, GlobalExceptionHandler.class,
            AdminAiDashboardController.class, AdminCustomerDashboardController.class,
            StaffDashboardController.class, ManagerDashboardController.class, BakerDashboardController.class})
    static class MvcConfig {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token).header("alg", "RS256")
                    .subject("00000000-0000-0000-0000-000000000001").claim("role", token).build();
        }

        @Bean
        SecurityExceptionHandler securityExceptionHandler() {
            return new SecurityExceptionHandler(JsonMapper.builder().build());
        }

        @Bean
        AdminAiDashboardService adminAiDashboardService() {
            return mock(AdminAiDashboardService.class);
        }

        @Bean
        AdminCustomerDashboardService adminCustomerDashboardService() {
            return mock(AdminCustomerDashboardService.class);
        }

        @Bean
        StaffDashboardService staffDashboardService() {
            return mock(StaffDashboardService.class);
        }

        @Bean
        ManagerDashboardService managerDashboardService() {
            return mock(ManagerDashboardService.class);
        }

        @Bean
        BakerDashboardService bakerDashboardService() {
            return mock(BakerDashboardService.class);
        }
    }
}
