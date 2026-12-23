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

class RecipeAuthorizationTest {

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
    void recipeContentWrites_eachRole_shouldAllowOnlyAdminManagerAndBakerStaff() throws Exception {
        List<Endpoint> endpoints = List.of(
                new Endpoint(HttpMethod.POST, "/api/v1/recipes"),
                new Endpoint(HttpMethod.PUT, "/api/v1/recipes/id"),
                new Endpoint(HttpMethod.PATCH, "/api/v1/recipes/id/status"),
                new Endpoint(HttpMethod.POST, "/api/v1/recipes/videos/render"),
                new Endpoint(HttpMethod.DELETE, "/api/v1/recipes/id/videos/render"),
                new Endpoint(HttpMethod.DELETE, "/api/v1/recipes/videos/clips/id"),
                new Endpoint(HttpMethod.GET, "/api/v1/recipes/id/videos/render"),
                new Endpoint(HttpMethod.GET, "/api/v1/recipes/import-template"),
                new Endpoint(HttpMethod.POST, "/api/v1/recipes/import"),
                new Endpoint(HttpMethod.POST, "/api/v1/admin/recipes/video-extractions/preview"),
                new Endpoint(HttpMethod.POST, "/api/v1/ingredients/id/aliases"),
                new Endpoint(HttpMethod.PUT, "/api/v1/ingredients/id/aliases/alias"),
                new Endpoint(HttpMethod.DELETE, "/api/v1/ingredients/id/aliases/alias"));
        List<String> resources = List.of("recipe-steps", "recipe-ingredients", "recipe-tools",
                "recipe-step-ingredients", "recipe-step-tools", "ingredients", "tools", "recipe-categories");
        List<Endpoint> all = new java.util.ArrayList<>(endpoints);
        for (String resource : resources) {
            all.add(new Endpoint(HttpMethod.POST, "/api/v1/" + resource));
            all.add(new Endpoint(HttpMethod.PUT, "/api/v1/" + resource + "/id"));
            all.add(new Endpoint(HttpMethod.DELETE, "/api/v1/" + resource + "/id"));
        }
        for (Endpoint endpoint : all) {
            assertStatus(endpoint, "ADMIN", 200);
            assertStatus(endpoint, "MANAGER", 200);
            assertStatus(endpoint, "BAKER_STAFF", 200);
            assertStatus(endpoint, "STAFF", 403);
            assertStatus(endpoint, "CUSTOMER", 403);
            assertStatus(endpoint, null, 401);
        }
    }

    @Test
    void ratingAndBookmarkWrites_eachRole_shouldAllowOnlyCustomer() throws Exception {
        for (String resource : List.of("recipe-ratings", "recipe-bookmarks")) {
            for (Endpoint endpoint : List.of(
                    new Endpoint(HttpMethod.POST, "/api/v1/" + resource),
                    new Endpoint(HttpMethod.PUT, "/api/v1/" + resource + "/id"),
                    new Endpoint(HttpMethod.DELETE, "/api/v1/" + resource + "/id"))) {
                assertStatus(endpoint, "CUSTOMER", 200);
                assertStatus(endpoint, "ADMIN", 403);
                assertStatus(endpoint, null, 401);
            }
        }
        assertStatus(new Endpoint(HttpMethod.POST, "/api/v1/recipes/video-extractions"), "CUSTOMER", 200);
        assertStatus(new Endpoint(HttpMethod.POST, "/api/v1/recipes/video-extractions"), "ADMIN", 403);
        for (String path : List.of("/jobs/id", "/recipes/id/quality")) {
            Endpoint endpoint = new Endpoint(HttpMethod.GET, "/api/v1/recipes/video-extractions" + path);
            assertStatus(endpoint, "CUSTOMER", 200);
            assertStatus(endpoint, "ADMIN", 403);
            assertStatus(endpoint, null, 401);
        }
    }

    @Test
    void recipeReads_anonymous_shouldBeAllowed() throws Exception {
        List<String> paths = List.of(
                "/api/v1/recipes/id", "/api/v1/recipes/search",
                "/api/v1/recipe-steps", "/api/v1/recipe-steps/id", "/api/v1/recipe-steps/recipe/id",
                "/api/v1/recipe-ingredients/recipe/id", "/api/v1/recipe-tools/recipe/id",
                "/api/v1/recipe-step-ingredients/recipe-step/id", "/api/v1/recipe-step-tools/recipe-step/id",
                "/api/v1/ingredients", "/api/v1/ingredients/id", "/api/v1/tools", "/api/v1/tools/id",
                "/api/v1/recipe-categories", "/api/v1/recipe-categories/id",
                "/api/v1/recipe-ratings", "/api/v1/recipe-ratings/id",
                "/api/v1/recipe-ratings/recipe/id", "/api/v1/recipe-ratings/user/id",
                "/api/v1/recipe-comments/recipe/id");
        for (String path : paths) {
            assertStatus(new Endpoint(HttpMethod.GET, path), null, 200);
        }
    }

    @Test
    void loginOnlyEndpoints_anonymous_shouldBeUnauthorized() throws Exception {
        for (Endpoint endpoint : List.of(
                new Endpoint(HttpMethod.GET, "/api/v1/ingredients/id/aliases"),
                new Endpoint(HttpMethod.GET, "/api/v1/recipe-bookmarks"),
                new Endpoint(HttpMethod.GET, "/api/v1/recipe-bookmarks/id"),
                new Endpoint(HttpMethod.GET, "/api/v1/recipe-bookmarks/user/id"),
                new Endpoint(HttpMethod.POST, "/api/v1/recipe-comments"),
                new Endpoint(HttpMethod.PUT, "/api/v1/recipe-comments/id"),
                new Endpoint(HttpMethod.DELETE, "/api/v1/recipe-comments/id"))) {
            assertStatus(endpoint, "CUSTOMER", 200);
            assertStatus(endpoint, "STAFF", 200);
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
        @RequestMapping({"/api/v1/recipes/**", "/api/v1/admin/recipes/**", "/api/v1/ingredients/**",
                "/api/v1/recipe-steps/**", "/api/v1/recipe-ingredients/**", "/api/v1/recipe-tools/**",
                "/api/v1/recipe-step-ingredients/**", "/api/v1/recipe-step-tools/**", "/api/v1/tools/**",
                "/api/v1/recipe-categories/**", "/api/v1/recipe-ratings/**", "/api/v1/recipe-bookmarks/**",
                "/api/v1/recipe-comments/**"})
        String reachedController() {
            return "authorized";
        }
    }
}
