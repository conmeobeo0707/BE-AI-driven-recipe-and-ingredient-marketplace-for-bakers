package com.manhnv.capstonebakerai.identity.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.identity.dto.MessageResponse;
import com.manhnv.capstonebakerai.identity.entity.VerificationCode;
import com.manhnv.capstonebakerai.identity.enums.VerificationPurpose;
import com.manhnv.capstonebakerai.identity.event.PasswordResetRequestedEvent;
import com.manhnv.capstonebakerai.identity.exception.IdentityErrorCode;
import com.manhnv.capstonebakerai.identity.repository.RefreshTokenRepository;
import com.manhnv.capstonebakerai.identity.repository.VerificationCodeRepository;
import com.manhnv.capstonebakerai.identity.security.AuthRateLimiter;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for PasswordResetServiceImpl (forgot password).
 * UTCID numbers match sheets "RequestPasswordReset", "VerifyResetCode" and "ResetPassword" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class PasswordResetServiceImplTest {

    private static final String EMAIL = "an@example.com";
    private static final String UNKNOWN_EMAIL = "ghost@example.com";
    private static final String CODE = "123456";
    private static final String WRONG_CODE = "654321";
    private static final String NEW_PASSWORD = "NewStrongPass123";
    private static final String GENERIC_REQUEST_MESSAGE =
            "If an active account exists, a password reset code has been sent";
    private static final String CODE_VERIFIED_MESSAGE = "Code verified. Submit the code again with a new password";
    private static final String RESET_MESSAGE = "Password reset successfully. Please log in again";
    private static final PasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();
    private static final String OLD_PASSWORD_HASH = PASSWORD_ENCODER.encode("OldPass123");

    @Mock UserRepository userRepository;
    @Mock VerificationCodeRepository codeRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock ApplicationEventPublisher eventPublisher;

    private PasswordResetServiceImpl passwordResetService;
    private User user;

    @BeforeEach
    void setUp() {
        // Real rate limiter so the per-email limits (3 / hour, 10 / 15 min, 5 / 15 min) are tested for real.
        passwordResetService = new PasswordResetServiceImpl(userRepository, codeRepository, refreshTokenRepository,
                PASSWORD_ENCODER, eventPublisher, new AuthRateLimiter());
        ReflectionTestUtils.setField(passwordResetService, "codeExpiration", Duration.ofMinutes(10));
        ReflectionTestUtils.setField(passwordResetService, "resendCooldown", Duration.ofMinutes(1));

        user = new User();
        user.setUserId(UUID.randomUUID());
        user.setEmail(EMAIL);
        user.setPassword(OLD_PASSWORD_HASH);
        user.setStatus(UserStatus.ACTIVE);
    }

    // ---------- helpers ----------

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private static void assertAppException(ThrowingCallable call, IdentityErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    /** Lookup used by requestCode and resetPassword (pessimistic lock). */
    private void givenUserFoundForUpdate() {
        when(userRepository.findByEmailIgnoreCaseForUpdate(EMAIL)).thenReturn(Optional.of(user));
    }

    /** Lookup used by verifyCode. */
    private void givenUserFound() {
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
    }

    /** Previous PASSWORD_RESET row as seen by requestCode. */
    private VerificationCode givenPreviousRequest(LocalDateTime createdAt) {
        VerificationCode previous = resetCode("111111", createdAt.plusMinutes(10));
        previous.setCreatedAt(createdAt);
        when(codeRepository.findByUserUserIdAndPurpose(user.getUserId(), VerificationPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(previous));
        return previous;
    }

    /** Stored reset code (raw value 123456) as seen by verifyCode and resetPassword. */
    private VerificationCode givenStoredCode(LocalDateTime expiresAt) {
        VerificationCode stored = resetCode(CODE, expiresAt);
        when(codeRepository.findByUserIdAndPurposeForUpdate(user.getUserId(), VerificationPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(stored));
        return stored;
    }

    private void givenNoStoredCode() {
        when(codeRepository.findByUserIdAndPurposeForUpdate(user.getUserId(), VerificationPurpose.PASSWORD_RESET))
                .thenReturn(Optional.empty());
    }

    private VerificationCode resetCode(String rawCode, LocalDateTime expiresAt) {
        VerificationCode code = new VerificationCode();
        code.setUser(user);
        code.setPurpose(VerificationPurpose.PASSWORD_RESET);
        code.setCodeHash(PASSWORD_ENCODER.encode(rawCode));
        code.setCreatedAt(expiresAt.minusMinutes(10));
        code.setExpiresAt(expiresAt);
        return code;
    }

    /** A new 6-digit code was hashed, saved with a 10-minute expiry and handed to the mail event. Returns the saved row. */
    private VerificationCode assertCodeIssued() {
        ArgumentCaptor<VerificationCode> saved = ArgumentCaptor.forClass(VerificationCode.class);
        verify(codeRepository).save(saved.capture());
        ArgumentCaptor<PasswordResetRequestedEvent> event = ArgumentCaptor.forClass(PasswordResetRequestedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());

        VerificationCode code = saved.getValue();
        String rawCode = event.getValue().code();
        assertThat(rawCode).matches("\\d{6}");
        assertThat(event.getValue().userId()).isEqualTo(user.getUserId());
        assertThat(event.getValue().email()).isEqualTo(EMAIL);
        assertThat(code.getUser()).isSameAs(user);
        assertThat(code.getPurpose()).isEqualTo(VerificationPurpose.PASSWORD_RESET);
        assertThat(code.getCodeHash()).isNotEqualTo(rawCode);
        assertThat(PASSWORD_ENCODER.matches(rawCode, code.getCodeHash())).isTrue();
        assertThat(Duration.between(code.getCreatedAt(), code.getExpiresAt())).isEqualTo(Duration.ofMinutes(10));
        return code;
    }

    private void assertNoCodeIssued() {
        verify(codeRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    // ================= requestCode =================
    @Nested
    class RequestCode {

        // UTCID01
        @Test
        void requestCode_activeAccount_shouldIssueCode() {
            givenUserFoundForUpdate();

            MessageResponse response = passwordResetService.requestCode(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertCodeIssued();
        }

        // UTCID02
        @Test
        void requestCode_emailWithSpacesAndUppercase_shouldNormalizeAndIssueCode() {
            givenUserFoundForUpdate();

            MessageResponse response = passwordResetService.requestCode("  AN@Example.COM ");

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertCodeIssued();
            verify(userRepository).findByEmailIgnoreCaseForUpdate(EMAIL);
        }

        // UTCID03
        @Test
        void requestCode_emailNotRegistered_shouldReturnGenericMessageWithoutCode() {
            when(userRepository.findByEmailIgnoreCaseForUpdate(UNKNOWN_EMAIL)).thenReturn(Optional.empty());

            MessageResponse response = passwordResetService.requestCode(UNKNOWN_EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertNoCodeIssued();
        }

        // UTCID04
        @Test
        void requestCode_blockedAccount_shouldReturnGenericMessageWithoutCode() {
            user.setStatus(UserStatus.BLOCKED);
            givenUserFoundForUpdate();

            MessageResponse response = passwordResetService.requestCode(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertNoCodeIssued();
        }

        // UTCID05
        @Test
        void requestCode_inactiveAccount_shouldReturnGenericMessageWithoutCode() {
            user.setStatus(UserStatus.INACTIVE);
            givenUserFoundForUpdate();

            MessageResponse response = passwordResetService.requestCode(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertNoCodeIssued();
        }

        // UTCID06
        @Test
        void requestCode_previousCodeCreated5MinutesAgo_shouldOverwriteWithNewCode() {
            givenUserFoundForUpdate();
            VerificationCode previous = givenPreviousRequest(now().minusMinutes(5));
            String previousHash = previous.getCodeHash();

            MessageResponse response = passwordResetService.requestCode(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertThat(assertCodeIssued()).isSameAs(previous);
            assertThat(previous.getCodeHash()).isNotEqualTo(previousHash);
        }

        // UTCID07
        @Test
        void requestCode_previousCodeCreated61SecondsAgo_shouldIssueNewCode() {
            givenUserFoundForUpdate();
            givenPreviousRequest(now().minusSeconds(61));

            MessageResponse response = passwordResetService.requestCode(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertCodeIssued();
        }

        // UTCID08
        @Test
        void requestCode_previousCodeCreated59SecondsAgo_shouldNotIssueNewCode() {
            givenUserFoundForUpdate();
            givenPreviousRequest(now().minusSeconds(59));

            MessageResponse response = passwordResetService.requestCode(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
            assertNoCodeIssued();
        }

        // UTCID09
        @Test
        void requestCode_3rdRequestInOneHour_shouldStillBeAllowed() {
            when(userRepository.findByEmailIgnoreCaseForUpdate(UNKNOWN_EMAIL)).thenReturn(Optional.empty());
            passwordResetService.requestCode(UNKNOWN_EMAIL);
            passwordResetService.requestCode(UNKNOWN_EMAIL);

            MessageResponse response = passwordResetService.requestCode(UNKNOWN_EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_REQUEST_MESSAGE);
        }

        // UTCID10
        @Test
        void requestCode_4thRequestInOneHour_shouldThrowRateLimitExceeded() {
            when(userRepository.findByEmailIgnoreCaseForUpdate(UNKNOWN_EMAIL)).thenReturn(Optional.empty());
            for (int request = 1; request <= 3; request++) {
                passwordResetService.requestCode(UNKNOWN_EMAIL);
            }

            assertAppException(() -> passwordResetService.requestCode(UNKNOWN_EMAIL),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
        }
    }

    // ================= verifyCode =================
    @Nested
    class VerifyCode {

        // UTCID01
        @Test
        void verifyCode_correctCode_shouldConfirmAndKeepCode() {
            givenUserFound();
            givenStoredCode(now().plusMinutes(5));

            MessageResponse response = passwordResetService.verifyCode(EMAIL, CODE);

            assertThat(response.message()).isEqualTo(CODE_VERIFIED_MESSAGE);
            verify(codeRepository, never()).delete(any());
            assertThat(user.getPassword()).isEqualTo(OLD_PASSWORD_HASH);
        }

        // UTCID02
        @Test
        void verifyCode_emailWithSpacesAndUppercase_shouldNormalizeAndConfirm() {
            givenUserFound();
            givenStoredCode(now().plusMinutes(5));

            MessageResponse response = passwordResetService.verifyCode("  AN@Example.COM ", CODE);

            assertThat(response.message()).isEqualTo(CODE_VERIFIED_MESSAGE);
        }

        // UTCID03
        @Test
        void verifyCode_emailNotRegistered_shouldThrowInvalidCode() {
            when(userRepository.findByEmailIgnoreCase(UNKNOWN_EMAIL)).thenReturn(Optional.empty());

            assertAppException(() -> passwordResetService.verifyCode(UNKNOWN_EMAIL, CODE),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
        }

        // UTCID04
        @Test
        void verifyCode_blockedAccount_shouldThrowInvalidCode() {
            user.setStatus(UserStatus.BLOCKED);
            givenUserFound();

            assertAppException(() -> passwordResetService.verifyCode(EMAIL, CODE),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            verify(codeRepository, never()).findByUserIdAndPurposeForUpdate(any(), any());
        }

        // UTCID05
        @Test
        void verifyCode_noStoredCode_shouldThrowInvalidCode() {
            givenUserFound();
            givenNoStoredCode();

            assertAppException(() -> passwordResetService.verifyCode(EMAIL, CODE),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
        }

        // UTCID06
        @Test
        void verifyCode_wrongCode_shouldThrowInvalidCode() {
            givenUserFound();
            givenStoredCode(now().plusMinutes(5));

            assertAppException(() -> passwordResetService.verifyCode(EMAIL, WRONG_CODE),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
        }

        // UTCID07
        @Test
        void verifyCode_codeExpired5MinutesAgo_shouldThrowInvalidCode() {
            givenUserFound();
            givenStoredCode(now().minusMinutes(5));

            assertAppException(() -> passwordResetService.verifyCode(EMAIL, CODE),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
        }

        // UTCID08
        @Test
        void verifyCode_codeExpiresIn3Seconds_shouldConfirm() {
            givenUserFound();
            givenStoredCode(now().plusSeconds(3));

            MessageResponse response = passwordResetService.verifyCode(EMAIL, CODE);

            assertThat(response.message()).isEqualTo(CODE_VERIFIED_MESSAGE);
        }

        // UTCID09
        @Test
        void verifyCode_codeExpired1SecondAgo_shouldThrowInvalidCode() {
            givenUserFound();
            givenStoredCode(now().minusSeconds(1));

            assertAppException(() -> passwordResetService.verifyCode(EMAIL, CODE),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
        }

        // UTCID10
        @Test
        void verifyCode_10thAttemptIn15Minutes_shouldStillBeAllowed() {
            givenUserFound();
            givenStoredCode(now().plusMinutes(5));
            for (int attempt = 1; attempt <= 9; attempt++) {
                assertAppException(() -> passwordResetService.verifyCode(EMAIL, "000000"),
                        IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            }

            MessageResponse response = passwordResetService.verifyCode(EMAIL, CODE);

            assertThat(response.message()).isEqualTo(CODE_VERIFIED_MESSAGE);
        }

        // UTCID11
        @Test
        void verifyCode_11thAttemptIn15Minutes_shouldThrowRateLimitExceeded() {
            givenUserFound();
            givenStoredCode(now().plusMinutes(5));
            for (int attempt = 1; attempt <= 10; attempt++) {
                assertAppException(() -> passwordResetService.verifyCode(EMAIL, "000000"),
                        IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            }

            assertAppException(() -> passwordResetService.verifyCode(EMAIL, CODE),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
        }
    }

    // ================= resetPassword =================
    @Nested
    class ResetPassword {

        private void assertPasswordReset(MessageResponse response, String newPassword, VerificationCode stored) {
            assertThat(response.message()).isEqualTo(RESET_MESSAGE);
            assertThat(user.getPassword()).isNotEqualTo(newPassword);
            assertThat(PASSWORD_ENCODER.matches(newPassword, user.getPassword())).isTrue();
            assertThat(user.getUpdatedAt()).isNotNull();
            verify(codeRepository).delete(stored);
            verify(refreshTokenRepository).revokeAllActiveByUser(eq(user), any(LocalDateTime.class));
        }

        private void assertPasswordUnchanged() {
            assertThat(user.getPassword()).isEqualTo(OLD_PASSWORD_HASH);
            verify(codeRepository, never()).delete(any());
            verify(refreshTokenRepository, never()).revokeAllActiveByUser(any(), any());
        }

        // UTCID01
        @Test
        void resetPassword_correctCode_shouldResetPasswordAndRevokeSessions() {
            givenUserFoundForUpdate();
            VerificationCode stored = givenStoredCode(now().plusMinutes(5));

            MessageResponse response = passwordResetService.resetPassword(EMAIL, CODE, NEW_PASSWORD);

            assertPasswordReset(response, NEW_PASSWORD, stored);
        }

        // UTCID02
        @Test
        void resetPassword_emailWithSpacesAndUppercase_shouldNormalizeAndReset() {
            givenUserFoundForUpdate();
            VerificationCode stored = givenStoredCode(now().plusMinutes(5));

            MessageResponse response = passwordResetService.resetPassword("  AN@Example.COM ", CODE, NEW_PASSWORD);

            assertPasswordReset(response, NEW_PASSWORD, stored);
        }

        // UTCID03
        @Test
        void resetPassword_emailNotRegistered_shouldThrowInvalidCode() {
            when(userRepository.findByEmailIgnoreCaseForUpdate(UNKNOWN_EMAIL)).thenReturn(Optional.empty());

            assertAppException(() -> passwordResetService.resetPassword(UNKNOWN_EMAIL, CODE, NEW_PASSWORD),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            verifyNoInteractions(refreshTokenRepository);
        }

        // UTCID04
        @Test
        void resetPassword_blockedAccount_shouldThrowInvalidCode() {
            user.setStatus(UserStatus.BLOCKED);
            givenUserFoundForUpdate();

            assertAppException(() -> passwordResetService.resetPassword(EMAIL, CODE, NEW_PASSWORD),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            assertPasswordUnchanged();
        }

        // UTCID05
        @Test
        void resetPassword_noStoredCode_shouldThrowInvalidCode() {
            givenUserFoundForUpdate();
            givenNoStoredCode();

            assertAppException(() -> passwordResetService.resetPassword(EMAIL, CODE, NEW_PASSWORD),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            assertPasswordUnchanged();
        }

        // UTCID06
        @Test
        void resetPassword_wrongCode_shouldThrowInvalidCode() {
            givenUserFoundForUpdate();
            givenStoredCode(now().plusMinutes(5));

            assertAppException(() -> passwordResetService.resetPassword(EMAIL, WRONG_CODE, NEW_PASSWORD),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            assertPasswordUnchanged();
        }

        // UTCID07
        @Test
        void resetPassword_codeExpired5MinutesAgo_shouldThrowInvalidCode() {
            givenUserFoundForUpdate();
            givenStoredCode(now().minusMinutes(5));

            assertAppException(() -> passwordResetService.resetPassword(EMAIL, CODE, NEW_PASSWORD),
                    IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            assertPasswordUnchanged();
        }

        // UTCID08
        @Test
        void resetPassword_newPasswordMinLength8_shouldReset() {
            givenUserFoundForUpdate();
            VerificationCode stored = givenStoredCode(now().plusMinutes(5));

            MessageResponse response = passwordResetService.resetPassword(EMAIL, CODE, "Pass1234");

            assertPasswordReset(response, "Pass1234", stored);
        }

        // UTCID09
        @Test
        void resetPassword_newPasswordMaxLength72Ascii_shouldReset() {
            givenUserFoundForUpdate();
            VerificationCode stored = givenStoredCode(now().plusMinutes(5));
            String newPassword = "A".repeat(72);

            MessageResponse response = passwordResetService.resetPassword(EMAIL, CODE, newPassword);

            assertPasswordReset(response, newPassword, stored);
        }

        // UTCID10
        // DF-PWD-01 (fixed): 72 characters with Vietnamese accents are more than 72 bytes, which BCrypt cannot hash.
        @Test
        void resetPassword_newPassword72VietnameseCharacters_shouldThrowPasswordTooLong() {
            String newPassword = "Mậtkhẩu".repeat(11).substring(0, 72);
            assertThat(newPassword).hasSize(72);

            assertAppException(() -> passwordResetService.resetPassword(EMAIL, CODE, newPassword),
                    IdentityErrorCode.PASSWORD_TOO_LONG);
            verify(userRepository, never()).findByEmailIgnoreCaseForUpdate(any());
            verify(codeRepository, never()).delete(any());
            verify(refreshTokenRepository, never()).revokeAllActiveByUser(any(), any());
        }

        // UTCID11
        @Test
        void resetPassword_5thAttemptIn15Minutes_shouldStillBeAllowed() {
            givenUserFoundForUpdate();
            VerificationCode stored = givenStoredCode(now().plusMinutes(5));
            for (int attempt = 1; attempt <= 4; attempt++) {
                assertAppException(() -> passwordResetService.resetPassword(EMAIL, "000000", NEW_PASSWORD),
                        IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            }

            MessageResponse response = passwordResetService.resetPassword(EMAIL, CODE, NEW_PASSWORD);

            assertPasswordReset(response, NEW_PASSWORD, stored);
        }

        // UTCID12
        @Test
        void resetPassword_6thAttemptIn15Minutes_shouldThrowRateLimitExceeded() {
            givenUserFoundForUpdate();
            givenStoredCode(now().plusMinutes(5));
            for (int attempt = 1; attempt <= 5; attempt++) {
                assertAppException(() -> passwordResetService.resetPassword(EMAIL, "000000", NEW_PASSWORD),
                        IdentityErrorCode.INVALID_PASSWORD_RESET_CODE);
            }

            assertAppException(() -> passwordResetService.resetPassword(EMAIL, CODE, NEW_PASSWORD),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
            assertPasswordUnchanged();
        }
    }
}
