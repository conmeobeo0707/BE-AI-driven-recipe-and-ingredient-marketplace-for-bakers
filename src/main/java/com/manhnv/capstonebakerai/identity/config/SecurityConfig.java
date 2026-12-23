package com.manhnv.capstonebakerai.identity.config;

import com.manhnv.capstonebakerai.common.exception.SecurityExceptionHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] RECIPE_STAFF_ITEM_PATHS = {
            "/api/v1/recipe-steps/{id}",
            "/api/v1/recipe-ingredients/{id}",
            "/api/v1/recipe-tools/{id}",
            "/api/v1/recipe-step-ingredients/{id}",
            "/api/v1/recipe-step-tools/{id}",
            "/api/v1/ingredients/{id}",
            "/api/v1/tools/{id}",
            "/api/v1/units/{id}",
            "/api/v1/recipe-categories/{id}"
    };

    private static final String[] CATALOG_APPROVE_PATHS = {
            "/api/v1/ingredients/{id}/approve",
            "/api/v1/tools/{id}/approve",
            "/api/v1/units/{id}/approve"
    };

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();

        authoritiesConverter.setAuthoritiesClaimName("role");
        authoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);
        return converter;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            SecurityExceptionHandler securityExceptionHandler
    ) throws Exception {
        // Public auth endpoints ignore any Authorization header, so a stale access token
        // left in the client cannot turn these calls into a 401.
        var publicAuthEndpoints = new OrRequestMatcher(
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/register"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/verify-email"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/resend-verification"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/login"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/refresh"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/logout"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/forgot-password"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/forgot-password/verify"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/reset-password"),
                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/media/videos/webhook"));
        var bearerTokenResolver = new DefaultBearerTokenResolver();
        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(securityExceptionHandler)
                        .accessDeniedHandler(securityExceptionHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/v1/auth/register",
                                "/api/v1/auth/verify-email",
                                "/api/v1/auth/resend-verification",
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/logout",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/forgot-password/verify",
                                "/api/v1/auth/reset-password",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml",
                                "/v3/api-docs.yaml/**"
                        ).permitAll()
                        .requestMatchers(
                                "/api/v1/notifications/**"
                        ).permitAll()
                        .requestMatchers(
                                "/api/v1/payos/webhook",
                                "/api/v1/webhooks/goship"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/media/videos/webhook").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/recipe-comments", "/api/v1/recipe-comments/**").permitAll()
                        .requestMatchers(
                                "/ws/**"
                        ).permitAll()
                        // Swagger / OpenAPI cho phép public
                        .requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/swagger-ui/index.html",
                                "/v3/api-docs/**",
                                "/v3/api-docs",
                                "/v3/api-docs.yaml",
                                "/swagger-resources/**",
                                "/webjars/**"
                        ).permitAll()
                        .requestMatchers(
                                "/api/v1/admin/accounts",
                                "/api/v1/admin/accounts/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/admin/customers",
                                "/api/v1/admin/customers/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/admin/dashboard",
                                "/api/v1/admin/dashboard/**"
                        ).hasRole("ADMIN")
                        .requestMatchers("/api/v1/staff/dashboard/**")
                        .hasAnyRole("STAFF", "MANAGER")
                        .requestMatchers("/api/v1/staff/reports/top-products", "/api/v1/staff/reports/inventory-health")
                        .hasRole("MANAGER")
                        .requestMatchers("/api/v1/recipes/dashboard/**")
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/products/low-stock/alerts")
                        .hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers("/api/v1/staff/request-quotes", "/api/v1/staff/request-quotes/**")
                        .hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/v1/staff/orders", "/api/v1/staff/orders/quote-shipping-rates")
                        .hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/products", "/api/product-categories")
                        .hasRole("MANAGER")
                        .requestMatchers(HttpMethod.PUT, "/api/products/{id}", "/api/products/{id}/combo-items",
                                "/api/product-categories/{id}")
                        .hasRole("MANAGER")
                        .requestMatchers(HttpMethod.DELETE, "/api/products/{id}", "/api/product-categories/{id}")
                        .hasRole("MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/warehouse/stock-in",
                                "/api/warehouse/stock-in/{id}/complete", "/api/warehouse/stock-in/{id}/cancel")
                        .hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers(HttpMethod.PUT, "/api/warehouse/stock-in/{id}")
                        .hasAnyRole("MANAGER", "STAFF")
                        .requestMatchers(
                                "/api/v1/users/me",
                                "/api/v1/users/me/**"
                        )
                        .authenticated()
                        .requestMatchers(
                                "/api/v1/customers/me",
                                "/api/v1/customers/me/**"
                        )
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                "/api/v1/recommendations/**"
                        )
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                "/api/v1/admin/recommendations",
                                "/api/v1/admin/recommendations/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/ingredients/*/aliases"
                        ).authenticated()
                        .requestMatchers(
                                "/api/v1/ingredients/*/aliases",
                                "/api/v1/ingredients/*/aliases/**"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/units/*/aliases"
                        ).authenticated()
                        .requestMatchers(
                                "/api/v1/units/*/aliases",
                                "/api/v1/units/*/aliases/**"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.PATCH, CATALOG_APPROVE_PATHS)
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                "/api/v1/recipe-suggestions",
                                "/api/v1/recipe-suggestions/**"
                        )
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                "/api/v1/admin/hobbies",
                                "/api/v1/admin/hobbies/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/hobbies"
                        )
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        .requestMatchers(
                                "/api/v1/admin/allergens",
                                "/api/v1/admin/allergens/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/allergens"
                        )
                        .authenticated()
                        .requestMatchers(
                                "/api/v1/admin/recipes/video-extractions",
                                "/api/v1/admin/recipes/video-extractions/**"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.POST, "/api/v1/recipes/video-extractions"
                        ).hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/recipes/video-extractions/recipes/{recipeId}/quality"
                        ).hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/recipes/video-extractions/jobs/{jobId}"
                        ).hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/recipes/import-template"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.POST, "/api/v1/recipes/import"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.POST, "/api/v1/recipes/videos/render"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.DELETE, "/api/v1/recipes/videos/clips/{clipId}"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.DELETE, "/api/v1/recipes/{recipeId}/videos/render"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/recipes/{recipeId}/videos/render"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/recipes/{recipeId}/export-pdf"
                        ).authenticated()
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/recipes/search", "/api/v1/recipes/{recipeId}"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/recipes")
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/recipes/{recipeId}")
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/recipes/{recipeId}/status")
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/recipes/{recipeId}/permanent")
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF", "CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/recipe-steps", "/api/v1/recipe-steps/**",
                                "/api/v1/recipe-ingredients", "/api/v1/recipe-ingredients/**",
                                "/api/v1/recipe-tools", "/api/v1/recipe-tools/**",
                                "/api/v1/recipe-step-ingredients", "/api/v1/recipe-step-ingredients/**",
                                "/api/v1/recipe-step-tools", "/api/v1/recipe-step-tools/**",
                                "/api/v1/ingredients", "/api/v1/ingredients/{ingredientId}",
                                "/api/v1/tools", "/api/v1/tools/{toolId}",
                                "/api/v1/units", "/api/v1/units/{unitId}",
                                "/api/v1/recipe-categories", "/api/v1/recipe-categories/{categoryId}",
                                "/api/v1/recipe-ratings", "/api/v1/recipe-ratings/**"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/recipe-steps",
                                "/api/v1/recipe-ingredients",
                                "/api/v1/recipe-tools",
                                "/api/v1/recipe-step-ingredients",
                                "/api/v1/recipe-step-tools",
                                "/api/v1/ingredients",
                                "/api/v1/tools",
                                "/api/v1/units",
                                "/api/v1/recipe-categories"
                        ).hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.PUT, RECIPE_STAFF_ITEM_PATHS)
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.DELETE, RECIPE_STAFF_ITEM_PATHS)
                        .hasAnyRole("ADMIN", "MANAGER", "BAKER_STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/v1/recipe-ratings", "/api/v1/recipe-bookmarks")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/recipe-ratings/{id}", "/api/v1/recipe-bookmarks/{id}")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/recipe-ratings/{id}", "/api/v1/recipe-bookmarks/{id}")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/recipe-bookmarks",
                                "/api/v1/recipe-bookmarks/{id}",
                                "/api/v1/recipe-bookmarks/user/{customerId}"
                        ).authenticated()
                        .requestMatchers(
                                "/api/v1/recipe-comments",
                                "/api/v1/recipe-comments/{id}"
                        ).authenticated()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        // Public auth endpoints work without the old access token.
                        .bearerTokenResolver(request -> publicAuthEndpoints.matches(request)
                                ? null : bearerTokenResolver.resolve(request))
                        .authenticationEntryPoint(securityExceptionHandler)
                        .accessDeniedHandler(securityExceptionHandler)
                        .jwt(jwt -> jwt
                                .jwtAuthenticationConverter(jwtAuthenticationConverter)));

        return http.build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origin}") String frontendOrigin
    ) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(frontendOrigin));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-Auth-Request"));
        configuration.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, HttpHeaders.CONTENT_DISPOSITION));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
