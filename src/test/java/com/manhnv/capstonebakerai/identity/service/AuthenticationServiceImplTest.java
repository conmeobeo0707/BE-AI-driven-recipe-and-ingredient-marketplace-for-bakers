package com.manhnv.capstonebakerai.identity.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.RetryLaterException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.identity.dto.AuthenticationResult;
import com.manhnv.capstonebakerai.identity.dto.LoginRequest;
import com.manhnv.capstonebakerai.identity.dto.LoginResponse;
import com.manhnv.capstonebakerai.identity.dto.MessageResponse;
import com.manhnv.capstonebakerai.identity.entity.RefreshToken;
import com.manhnv.capstonebakerai.identity.exception.IdentityErrorCode;
import com.manhnv.capstonebakerai.identity.repository.RefreshTokenRepository;
import com.manhnv.capstonebakerai.identity.security.AuthRateLimiter;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import io.github.bucket4j.TimeMeter;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for AuthenticationServiceImpl (login, refresh, logout).
 * UTCID numbers match sheets "Login", "RefreshToken" and "Logout" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class AuthenticationServiceImplTest {

    private static final String EMAIL = "an@example.com";
    private static final String PASSWORD = "StrongPass123";
    private static final String WRONG_PASSWORD = "WrongPass123";
    private static final String ACCESS_TOKEN = "access.jwt.token";
    private static final String RAW_REFRESH_TOKEN = "stored-refresh-token-value";
    private static final PasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();
    private static final String PASSWORD_HASH = PASSWORD_ENCODER.encode(PASSWORD);

    @Mock UserRepository userRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock JwtEncoder jwtEncoder;
    @Mock CustomerRepository customerRepository;

    private AuthenticationServiceImpl authenticationService;
    private User user;
    private Customer customer;
    private final UUID newRefreshTokenId = UUID.randomUUID();
    private JwtEncoderParameters encodedJwt;
    private final ManualClock clock = new ManualClock();

    /** Rate-limiter clock the tests move forward instead of waiting. */
    private static class ManualClock implements TimeMeter {
        private long nanos;

        void advance(Duration duration) {
            nanos += duration.toNanos();
        }

        @Override
        public long currentTimeNanos() {
            return nanos;
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }
    }

    @BeforeEach
    void setUp() {
        // Real rate limiter so the 5 failed attempts / 15 minutes limit is tested for real.
        authenticationService = new AuthenticationServiceImpl(userRepository, refreshTokenRepository,
                PASSWORD_ENCODER, jwtEncoder, customerRepository, new AuthRateLimiter(clock));
        ReflectionTestUtils.setField(authenticationService, "issuer", "capstone-baker-ai");
        ReflectionTestUtils.setField(authenticationService, "accessTokenTtl", Duration.ofMinutes(60));
        ReflectionTestUtils.setField(authenticationService, "refreshTokenTtl", Duration.ofDays(30));

        user = new User();
        user.setUserId(UUID.randomUUID());
        user.setEmail(EMAIL);
        user.setPassword(PASSWORD_HASH);
        user.setStatus(UserStatus.ACTIVE);
        user.setRole(Role.CUSTOMER);

        customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setUser(user);
        customer.setConfirmed(true);
    }

    // ---------- helpers ----------

    private void givenUserFoundByEmail() {
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
    }

    private void givenCustomer(boolean confirmed) {
        customer.setConfirmed(confirmed);
        when(customerRepository.findByUserId(user.getUserId())).thenReturn(Optional.of(customer));
    }

    /** Stubs JWT encoding and refresh-token insert, which every successful token issue needs. */
    private void givenTokensCanBeIssued() {
        when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenAnswer(invocation -> {
            encodedJwt = invocation.getArgument(0);
            return Jwt.withTokenValue(ACCESS_TOKEN)
                    .header("alg", encodedJwt.getJwsHeader().getAlgorithm().getName())
                    .claims(claims -> claims.putAll(encodedJwt.getClaims().getClaims()))
                    .build();
        });
        when(refreshTokenRepository.saveAndFlush(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken token = invocation.getArgument(0);
            token.setRefreshTokenId(newRefreshTokenId);
            return token;
        });
    }

    private RefreshToken givenStoredRefreshToken(LocalDateTime expiresAt, LocalDateTime revokedAt) {
        RefreshToken token = new RefreshToken();
        token.setRefreshTokenId(UUID.randomUUID());
        token.setUser(user);
        token.setTokenHash(sha256(RAW_REFRESH_TOKEN));
        token.setExpiresAt(expiresAt);
        token.setRevokedAt(revokedAt);
        when(refreshTokenRepository.findByTokenHashForUpdate(sha256(RAW_REFRESH_TOKEN))).thenReturn(Optional.of(token));
        return token;
    }

    private void failLogin(int times) {
        for (int attempt = 1; attempt <= times; attempt++) {
            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)),
                    IdentityErrorCode.INVALID_CREDENTIALS);
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private static void assertAppException(ThrowingCallable call, IdentityErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    /** Shared confirmations of an issued access + refresh token pair. */
    private void assertTokenPairIssued(AuthenticationResult result, Role role) {
        LoginResponse response = result.response();
        assertThat(response.accessToken()).isEqualTo(ACCESS_TOKEN);
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600);
        assertThat(response.userId()).isEqualTo(user.getUserId());
        assertThat(response.email()).isEqualTo(EMAIL);
        assertThat(response.role()).isEqualTo(role);

        assertThat(encodedJwt.getJwsHeader().getAlgorithm().getName()).isEqualTo("HS256");
        assertThat(encodedJwt.getClaims().getClaims().get("iss")).hasToString("capstone-baker-ai");
        assertThat(encodedJwt.getClaims().getSubject()).isEqualTo(user.getUserId().toString());
        assertThat(encodedJwt.getClaims().<String>getClaim("role")).isEqualTo(role.name());
        assertThat(Duration.between(encodedJwt.getClaims().getIssuedAt(), encodedJwt.getClaims().getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(60));

        assertThat(result.refreshToken()).matches("[A-Za-z0-9_-]{43}");
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).saveAndFlush(saved.capture());
        RefreshToken refreshToken = saved.getValue();
        assertThat(refreshToken.getUser()).isSameAs(user);
        assertThat(refreshToken.getTokenHash())
                .isEqualTo(sha256(result.refreshToken()))
                .isNotEqualTo(result.refreshToken());
        assertThat(Duration.between(now(), refreshToken.getExpiresAt()).toHours()).isBetween(30L * 24 - 1, 30L * 24);
    }

    private void assertNoTokenIssued() {
        verify(refreshTokenRepository, never()).saveAndFlush(any());
        verifyNoInteractions(jwtEncoder);
    }

    // ================= login =================
    @Nested
    class Login {

        // UTCID01
        @Test
        void login_verifiedCustomerCorrectPassword_shouldIssueTokens() {
            givenUserFoundByEmail();
            givenCustomer(true);
            givenTokensCanBeIssued();

            AuthenticationResult result = authenticationService.login(new LoginRequest(EMAIL, PASSWORD));

            assertTokenPairIssued(result, Role.CUSTOMER);
        }

        // UTCID02
        @Test
        void login_emailWithSpacesAndUppercase_shouldNormalizeAndIssueTokens() {
            givenUserFoundByEmail();
            givenCustomer(true);
            givenTokensCanBeIssued();

            AuthenticationResult result = authenticationService.login(new LoginRequest("  AN@Example.com ", PASSWORD));

            assertTokenPairIssued(result, Role.CUSTOMER);
            verify(userRepository).findByEmailIgnoreCase(EMAIL);
        }

        // UTCID03
        @Test
        void login_staffAccount_shouldIssueTokensWithoutCustomerCheck() {
            user.setRole(Role.STAFF);
            givenUserFoundByEmail();
            givenTokensCanBeIssued();

            AuthenticationResult result = authenticationService.login(new LoginRequest(EMAIL, PASSWORD));

            assertTokenPairIssued(result, Role.STAFF);
            verify(customerRepository, never()).findByUserId(any());
        }

        // UTCID04
        @Test
        void login_emailNotRegistered_shouldThrowInvalidCredentials() {
            when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

            assertAppException(() -> authenticationService.login(new LoginRequest("ghost@example.com", PASSWORD)),
                    IdentityErrorCode.INVALID_CREDENTIALS);
            assertNoTokenIssued();
        }

        // UTCID05
        @Test
        void login_wrongPassword_shouldThrowInvalidCredentials() {
            givenUserFoundByEmail();

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)),
                    IdentityErrorCode.INVALID_CREDENTIALS);
            assertNoTokenIssued();
        }

        // UTCID06
        @Test
        void login_blockedAccount_shouldThrowAccountDisabled() {
            user.setStatus(UserStatus.BLOCKED);
            givenUserFoundByEmail();

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, PASSWORD)),
                    IdentityErrorCode.ACCOUNT_DISABLED);
            assertNoTokenIssued();
        }

        // UTCID07
        @Test
        void login_inactiveAccount_shouldThrowAccountDisabled() {
            user.setStatus(UserStatus.INACTIVE);
            givenUserFoundByEmail();

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, PASSWORD)),
                    IdentityErrorCode.ACCOUNT_DISABLED);
            assertNoTokenIssued();
        }

        // UTCID08
        @Test
        void login_blockedAccountWrongPassword_shouldThrowInvalidCredentials() {
            user.setStatus(UserStatus.BLOCKED);
            givenUserFoundByEmail();

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)),
                    IdentityErrorCode.INVALID_CREDENTIALS);
            assertNoTokenIssued();
        }

        // UTCID09
        @Test
        void login_customerEmailNotVerified_shouldThrowEmailNotVerified() {
            givenUserFoundByEmail();
            givenCustomer(false);

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, PASSWORD)),
                    IdentityErrorCode.EMAIL_NOT_VERIFIED);
            assertNoTokenIssued();
        }

        // UTCID10
        @Test
        void login_noCustomerRecord_shouldThrowEmailNotVerified() {
            givenUserFoundByEmail();
            when(customerRepository.findByUserId(user.getUserId())).thenReturn(Optional.empty());

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, PASSWORD)),
                    IdentityErrorCode.EMAIL_NOT_VERIFIED);
            assertNoTokenIssued();
        }

        // UTCID11
        @Test
        void login_5thFailedAttemptIn15Minutes_shouldStillThrowInvalidCredentials() {
            givenUserFoundByEmail();
            failLogin(4);

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)),
                    IdentityErrorCode.INVALID_CREDENTIALS);
        }

        // UTCID12
        @Test
        void login_6thFailedAttemptIn15Minutes_shouldThrowRateLimitExceeded() {
            givenUserFoundByEmail();
            failLogin(5);

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
        }

        // UTCID13
        @Test
        void login_correctPasswordAfter5FailedAttempts_shouldThrowRateLimitExceeded() {
            givenUserFoundByEmail();
            failLogin(5);

            assertThatThrownBy(() -> authenticationService.login(new LoginRequest(EMAIL, PASSWORD)))
                    .isInstanceOf(RetryLaterException.class)
                    .satisfies(exception -> {
                        RetryLaterException retryLater = (RetryLaterException) exception;
                        assertThat(retryLater.getErrorCode()).isEqualTo(IdentityErrorCode.RATE_LIMIT_EXCEEDED);
                        assertThat(retryLater.getRetryAfter()).isPositive().isLessThanOrEqualTo(Duration.ofMinutes(15));
                    });
            assertNoTokenIssued();
        }

        // UTCID14
        @Test
        void login_5FailedAttemptsOneEvery150Seconds_shouldStillLockTheEmail() {
            givenUserFoundByEmail();
            for (int attempt = 1; attempt <= 5; attempt++) {
                failLogin(1);
                clock.advance(Duration.ofMinutes(3).minusSeconds(30));
            }

            assertAppException(() -> authenticationService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
        }

        // UTCID15
        @Test
        void login_correctPasswordAfterLockWindowEnds_shouldIssueTokens() {
            givenUserFoundByEmail();
            givenCustomer(true);
            givenTokensCanBeIssued();
            failLogin(5);
            clock.advance(Duration.ofMinutes(15));

            AuthenticationResult result = authenticationService.login(new LoginRequest(EMAIL, PASSWORD));

            assertTokenPairIssued(result, Role.CUSTOMER);
        }
    }

    // ================= refresh =================
    @Nested
    class Refresh {

        // UTCID01
        @Test
        void refresh_validToken_shouldRotateToken() {
            givenCustomer(true);
            givenTokensCanBeIssued();
            RefreshToken oldToken = givenStoredRefreshToken(now().plusDays(10), null);

            AuthenticationResult result = authenticationService.refresh(RAW_REFRESH_TOKEN);

            assertTokenPairIssued(result, Role.CUSTOMER);
            assertThat(result.refreshToken()).isNotEqualTo(RAW_REFRESH_TOKEN);
            assertThat(oldToken.getRevokedAt()).isNotNull();
            assertThat(oldToken.getReplacedById()).isEqualTo(newRefreshTokenId);
        }

        // UTCID02
        @Test
        void refresh_staffToken_shouldRotateWithoutCustomerCheck() {
            user.setRole(Role.STAFF);
            givenTokensCanBeIssued();
            givenStoredRefreshToken(now().plusDays(10), null);

            AuthenticationResult result = authenticationService.refresh(RAW_REFRESH_TOKEN);

            assertTokenPairIssued(result, Role.STAFF);
            verify(customerRepository, never()).findByUserId(any());
        }

        // UTCID03
        @Test
        void refresh_nullToken_shouldThrowInvalidRefreshToken() {
            assertAppException(() -> authenticationService.refresh(null), IdentityErrorCode.INVALID_REFRESH_TOKEN);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID04
        @Test
        void refresh_emptyToken_shouldThrowInvalidRefreshToken() {
            assertAppException(() -> authenticationService.refresh(""), IdentityErrorCode.INVALID_REFRESH_TOKEN);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID05
        @Test
        void refresh_blankToken_shouldThrowInvalidRefreshToken() {
            assertAppException(() -> authenticationService.refresh("   "), IdentityErrorCode.INVALID_REFRESH_TOKEN);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID06
        @Test
        void refresh_unknownToken_shouldThrowInvalidRefreshToken() {
            when(refreshTokenRepository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.empty());

            assertAppException(() -> authenticationService.refresh("unknown-token"),
                    IdentityErrorCode.INVALID_REFRESH_TOKEN);
            assertNoTokenIssued();
        }

        // UTCID07
        @Test
        void refresh_revokedToken_shouldThrowInvalidRefreshToken() {
            givenStoredRefreshToken(now().plusDays(10), now().minusHours(1));

            assertAppException(() -> authenticationService.refresh(RAW_REFRESH_TOKEN),
                    IdentityErrorCode.INVALID_REFRESH_TOKEN);
            assertNoTokenIssued();
        }

        // UTCID08
        @Test
        void refresh_tokenExpired1DayAgo_shouldThrowInvalidRefreshToken() {
            givenStoredRefreshToken(now().minusDays(1), null);

            assertAppException(() -> authenticationService.refresh(RAW_REFRESH_TOKEN),
                    IdentityErrorCode.INVALID_REFRESH_TOKEN);
            assertNoTokenIssued();
        }

        // UTCID09
        @Test
        void refresh_tokenExpiresIn5Seconds_shouldRotateToken() {
            givenCustomer(true);
            givenTokensCanBeIssued();
            givenStoredRefreshToken(now().plusSeconds(5), null);

            AuthenticationResult result = authenticationService.refresh(RAW_REFRESH_TOKEN);

            assertTokenPairIssued(result, Role.CUSTOMER);
        }

        // UTCID10
        @Test
        void refresh_tokenExpired1SecondAgo_shouldThrowInvalidRefreshToken() {
            givenStoredRefreshToken(now().minusSeconds(1), null);

            assertAppException(() -> authenticationService.refresh(RAW_REFRESH_TOKEN),
                    IdentityErrorCode.INVALID_REFRESH_TOKEN);
        }

        // UTCID11
        @Test
        void refresh_blockedUser_shouldThrowAccountDisabledAndKeepOldToken() {
            user.setStatus(UserStatus.BLOCKED);
            RefreshToken oldToken = givenStoredRefreshToken(now().plusDays(10), null);

            assertAppException(() -> authenticationService.refresh(RAW_REFRESH_TOKEN),
                    IdentityErrorCode.ACCOUNT_DISABLED);
            assertThat(oldToken.getRevokedAt()).isNull();
            assertNoTokenIssued();
        }

        // UTCID12
        @Test
        void refresh_customerEmailNotVerified_shouldThrowEmailNotVerified() {
            givenCustomer(false);
            givenStoredRefreshToken(now().plusDays(10), null);

            assertAppException(() -> authenticationService.refresh(RAW_REFRESH_TOKEN),
                    IdentityErrorCode.EMAIL_NOT_VERIFIED);
            assertNoTokenIssued();
        }
    }

    // ================= logout =================
    @Nested
    class Logout {

        // UTCID01
        @Test
        void logout_activeToken_shouldRevokeToken() {
            RefreshToken token = givenStoredRefreshToken(now().plusDays(10), null);

            MessageResponse response = authenticationService.logout(RAW_REFRESH_TOKEN);

            assertThat(response.message()).isEqualTo("Logged out successfully");
            assertThat(token.getRevokedAt()).isNotNull();
        }

        // UTCID02
        @Test
        void logout_rotatedToken_shouldRevokeWholeChain() {
            LocalDateTime earlier = now().minusDays(2);
            RefreshToken first = givenStoredRefreshToken(now().plusDays(10), earlier);
            RefreshToken second = new RefreshToken();
            second.setRefreshTokenId(UUID.randomUUID());
            second.setRevokedAt(earlier);
            RefreshToken latest = new RefreshToken();
            latest.setRefreshTokenId(UUID.randomUUID());
            first.setReplacedById(second.getRefreshTokenId());
            second.setReplacedById(latest.getRefreshTokenId());
            when(refreshTokenRepository.findByIdForUpdate(second.getRefreshTokenId())).thenReturn(Optional.of(second));
            when(refreshTokenRepository.findByIdForUpdate(latest.getRefreshTokenId())).thenReturn(Optional.of(latest));

            MessageResponse response = authenticationService.logout(RAW_REFRESH_TOKEN);

            assertThat(response.message()).isEqualTo("Logged out successfully");
            assertThat(latest.getRevokedAt()).isNotNull();
            assertThat(first.getRevokedAt()).isEqualTo(earlier);
            assertThat(second.getRevokedAt()).isEqualTo(earlier);
        }

        // UTCID03
        @Test
        void logout_alreadyRevokedToken_shouldKeepRevokedAt() {
            LocalDateTime earlier = now().minusDays(1);
            RefreshToken token = givenStoredRefreshToken(now().plusDays(10), earlier);

            MessageResponse response = authenticationService.logout(RAW_REFRESH_TOKEN);

            assertThat(response.message()).isEqualTo("Logged out successfully");
            assertThat(token.getRevokedAt()).isEqualTo(earlier);
        }

        // UTCID04
        @Test
        void logout_unknownToken_shouldStillReturnSuccess() {
            when(refreshTokenRepository.findByTokenHashForUpdate(anyString())).thenReturn(Optional.empty());

            MessageResponse response = authenticationService.logout("unknown-token");

            assertThat(response.message()).isEqualTo("Logged out successfully");
            verify(refreshTokenRepository, never()).findByIdForUpdate(any());
        }

        // UTCID05
        @Test
        void logout_nullToken_shouldThrowInvalidRefreshToken() {
            assertAppException(() -> authenticationService.logout(null), IdentityErrorCode.INVALID_REFRESH_TOKEN);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID06
        @Test
        void logout_emptyToken_shouldThrowInvalidRefreshToken() {
            assertAppException(() -> authenticationService.logout(""), IdentityErrorCode.INVALID_REFRESH_TOKEN);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID07
        @Test
        void logout_blankToken_shouldThrowInvalidRefreshToken() {
            assertAppException(() -> authenticationService.logout("   "), IdentityErrorCode.INVALID_REFRESH_TOKEN);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID08
        @Test
        void logout_brokenRotationChain_shouldThrowIllegalState() {
            RefreshToken token = givenStoredRefreshToken(now().plusDays(10), null);
            UUID missingSuccessorId = UUID.randomUUID();
            token.setReplacedById(missingSuccessorId);
            when(refreshTokenRepository.findByIdForUpdate(missingSuccessorId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authenticationService.logout(RAW_REFRESH_TOKEN))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Broken refresh token rotation chain");
        }
    }
}
