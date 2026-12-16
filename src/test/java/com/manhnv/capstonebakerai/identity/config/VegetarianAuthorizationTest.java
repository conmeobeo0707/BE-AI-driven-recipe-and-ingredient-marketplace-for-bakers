package com.manhnv.capstonebakerai.identity.config;

import com.manhnv.capstonebakerai.common.exception.SecurityExceptionHandler;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * URL-level access rules (SecurityConfig) of the endpoints the vegetarian feature uses: who may tag ingredients,
 * who may set a diet, and which vegetarian filters are public. Controllers are replaced by a stub that answers 200.
 */
class VegetarianAuthorizationTest {

    private record Endpoint(HttpMethod method, String path) { }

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
    void taggingIngredients_shouldBeLimitedToAdminManagerAndBakerStaff() throws Exception {
        for (Endpoint endpoint : List.of(
                new Endpoint(HttpMethod.POST, "/api/v1/ingredients"),
                new Endpoint(HttpMethod.PUT, "/api/v1/ingredients/id"),
                new Endpoint(HttpMethod.PATCH, "/api/v1/ingredients/id/approve"))) {
            assertStatus(endpoint, "ADMIN", 200);
            assertStatus(endpoint, "MANAGER", 200);
            assertStatus(endpoint, "BAKER_STAFF", 200);
            assertStatus(endpoint, "STAFF", 403);
            assertStatus(endpoint, "CUSTOMER", 403);
            assertStatus(endpoint, null, 401);
        }
    }

    @Test
    void vegetarianFiltersAndTags_shouldBeReadableByAnyone() throws Exception {
        for (String path : List.of(
                "/api/v1/ingredients?vegetarianStatus=UNKNOWN",
                "/api/v1/ingredients/id",
                "/api/v1/recipes/search?vegetarianOnly=true",
                "/api/v1/recipes/id")) {
            assertStatus(new Endpoint(HttpMethod.GET, path), null, 200);
            assertStatus(new Endpoint(HttpMethod.GET, path), "CUSTOMER", 200);
        }
    }

    @Test
    void dietAndVegetarianSuggestions_shouldBeForCustomersOnly() throws Exception {
        for (Endpoint endpoint : List.of(
                new Endpoint(HttpMethod.PUT, "/api/v1/customers/me/diet"),
                new Endpoint(HttpMethod.GET, "/api/v1/customers/me"),
                new Endpoint(HttpMethod.POST, "/api/v1/recipe-suggestions"),
                new Endpoint(HttpMethod.GET, "/api/v1/recommendations/recipes"))) {
            assertStatus(endpoint, "CUSTOMER", 200);
            assertStatus(endpoint, "BAKER_STAFF", 403);
            assertStatus(endpoint, "ADMIN", 403);
            assertStatus(endpoint, null, 401);
        }
    }

    private void assertStatus(Endpoint endpoint, String role, int expectedStatus) throws Exception {
        var call = request(endpoint.method(), endpoint.path());
        if (role != null) call.header(HttpHeaders.AUTHORIZATION, "Bearer " + role);
        mvc.perform(call).andExpect(status().is(expectedStatus));
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, TestEndpoints.class})
    static class MvcConfig {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token).header("alg", "RS256")
                    .subject("test-account").claim("role", token).build();
        }

        @Bean
        SecurityExceptionHandler securityExceptionHandler() {
            return new SecurityExceptionHandler(JsonMapper.builder().build());
        }
    }

    @RestController
    static class TestEndpoints {
        @RequestMapping({"/api/v1/ingredients", "/api/v1/ingredients/**", "/api/v1/recipes/**",
                "/api/v1/customers/me", "/api/v1/customers/me/**", "/api/v1/recipe-suggestions",
                "/api/v1/recipe-suggestions/**", "/api/v1/recommendations/**"})
        String reachedController() {
            return "authorized";
        }
    }
}
