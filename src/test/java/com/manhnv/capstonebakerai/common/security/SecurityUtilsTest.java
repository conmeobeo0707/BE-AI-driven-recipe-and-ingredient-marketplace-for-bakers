package com.manhnv.capstonebakerai.common.security;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.CommonErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cases for SecurityUtils.getCurrentUserId.
 * UTCID numbers match sheet "GetCurrentUserId" in Report5_Unit Test.
 */
public class SecurityUtilsTest {

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static Jwt jwtWithSubject(String subject) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token").header("alg", "HS256").subject(subject)
                .claim("role", "CUSTOMER").issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
    }

    private static void assertUnauthenticated(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(CommonErrorCode.UNAUTHENTICATED);
    }

    // UTCID01
    @Test
    void getCurrentUserId_jwtAuthentication_shouldReturnSubjectAsUuid() {
        UUID userId = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwtWithSubject(userId.toString())));

        assertThat(SecurityUtils.getCurrentUserId()).isEqualTo(userId);
    }

    // UTCID02
    @Test
    void getCurrentUserId_noAuthentication_shouldThrowUnauthenticated() {
        assertUnauthenticated(SecurityUtils::getCurrentUserId);
    }

    // UTCID03
    @Test
    void getCurrentUserId_anonymousUser_shouldThrowUnauthenticated() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertUnauthenticated(SecurityUtils::getCurrentUserId);
    }

    // UTCID04
    @Test
    void getCurrentUserId_nonJwtPrincipal_shouldThrowUnauthenticated() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(UUID.randomUUID().toString(), null, List.of()));

        assertUnauthenticated(SecurityUtils::getCurrentUserId);
    }

    // UTCID05
    @Test
    void getCurrentUserId_subjectIsNotUuid_shouldThrowIllegalArgument() {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwtWithSubject("not-a-uuid")));

        assertThatThrownBy(SecurityUtils::getCurrentUserId).isInstanceOf(IllegalArgumentException.class);
    }
}
