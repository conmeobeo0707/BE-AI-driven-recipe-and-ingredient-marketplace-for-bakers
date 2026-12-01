package com.manhnv.capstonebakerai.identity.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.identity.dto.MessageResponse;
import com.manhnv.capstonebakerai.identity.entity.VerificationCode;
import com.manhnv.capstonebakerai.identity.enums.VerificationPurpose;
import com.manhnv.capstonebakerai.identity.event.EmailVerifiedEvent;
import com.manhnv.capstonebakerai.identity.exception.IdentityErrorCode;
import com.manhnv.capstonebakerai.identity.repository.VerificationCodeRepository;
import com.manhnv.capstonebakerai.identity.security.AuthRateLimiter;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for the email verification part of registration.
 * UTCID numbers match sheets "SendRegistrationCode", "VerifyEmail" and "ResendVerification" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class EmailVerificationServiceImplTest {

    private static final String EMAIL = "an@example.com";
    private static final String CODE = "123456";
    private static final String GENERIC_RESEND_MESSAGE =
            "If the account exists and is not verified, a new code has been sent";

    @Mock UserRepository userRepository;
    @Mock CustomerRepository customerRepository;
    @Mock VerificationCodeRepository verificationCodeRepository;
    @Mock EmailTemplateService emailTemplateService;
    @Mock ApplicationEventPublisher eventPublisher;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private EmailVerificationServiceImpl emailVerificationService;
    private User user;
    private Customer customer;

    @BeforeEach
    void setUp() {
        // Real rate limiter so the 10 / 15 min and 3 / 1 hour limits are tested for real.
        emailVerificationService = new EmailVerificationServiceImpl(userRepository, customerRepository,
                verificationCodeRepository, passwordEncoder, emailTemplateService, new AuthRateLimiter(),
                eventPublisher, Duration.ofMinutes(10));

        user = new User();
        user.setUserId(UUID.randomUUID());
        user.setEmail(EMAIL);

        customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setUser(user);
        customer.setConfirmed(false);
    }

    // ---------- helpers ----------

    private void givenUserFoundById() {
        when(userRepository.findById(user.getUserId())).thenReturn(Optional.of(user));
    }

    private void givenUserFoundByEmail() {
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
    }

    private void givenCustomer(boolean confirmed) {
        customer.setConfirmed(confirmed);
        when(customerRepository.findByUserId(user.getUserId())).thenReturn(Optional.of(customer));
    }

    private VerificationCode givenStoredCode(String rawCode, LocalDateTime expiresAt) {
        VerificationCode verification = new VerificationCode();
        verification.setUser(user);
        verification.setPurpose(VerificationPurpose.EMAIL_VERIFICATION);
        verification.setCodeHash(passwordEncoder.encode(rawCode));
        verification.setCreatedAt(expiresAt.minusMinutes(10));
        verification.setExpiresAt(expiresAt);
        when(verificationCodeRepository.findByUserUserIdAndPurpose(user.getUserId(), VerificationPurpose.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(verification));
        return verification;
    }

    private void givenNoStoredCode() {
        when(verificationCodeRepository.findByUserUserIdAndPurpose(user.getUserId(), VerificationPurpose.EMAIL_VERIFICATION))
                .thenReturn(Optional.empty());
    }

    private void givenMailServerFails() {
        doThrow(new MailSendException("SMTP server unavailable"))
                .when(emailTemplateService).send(anyString(), anyString(), anyString(), anyString(), anyMap());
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

    /** A new 6-digit code was hashed, stored with a 10-minute expiry and emailed to the user. Returns the saved row. */
    @SuppressWarnings("unchecked")
    private VerificationCode assertCodeSaved() {
        ArgumentCaptor<VerificationCode> saved = ArgumentCaptor.forClass(VerificationCode.class);
        verify(verificationCodeRepository).saveAndFlush(saved.capture());
        ArgumentCaptor<Map<String, String>> values = ArgumentCaptor.forClass(Map.class);
        verify(emailTemplateService).send(eq(EMAIL), eq("Mã xác minh email CrumbTrail"),
                eq("email-verification.html"), anyString(), values.capture());

        String sentCode = values.getValue().get("code");
        VerificationCode verification = saved.getValue();
        assertThat(sentCode).matches("\\d{6}");
        assertThat(verification.getUser()).isSameAs(user);
        assertThat(verification.getPurpose()).isEqualTo(VerificationPurpose.EMAIL_VERIFICATION);
        assertThat(verification.getCodeHash()).isNotEqualTo(sentCode);
        assertThat(passwordEncoder.matches(sentCode, verification.getCodeHash())).isTrue();
        assertThat(Duration.between(verification.getCreatedAt(), verification.getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(10));
        return verification;
    }

    private void assertNoCodeSent() {
        verify(verificationCodeRepository, never()).saveAndFlush(any());
        verifyNoInteractions(emailTemplateService);
    }

    // ================= sendRegistrationCode =================
    @Nested
    class SendRegistrationCode {

        // UTCID01
        @Test
        void sendRegistrationCode_unconfirmedCustomer_shouldSaveAndEmailNewCode() {
            givenUserFoundById();
            givenCustomer(false);
            when(verificationCodeRepository.findByUserUserIdAndPurpose(user.getUserId(), VerificationPurpose.EMAIL_VERIFICATION))
                    .thenReturn(Optional.empty());

            emailVerificationService.sendRegistrationCode(user.getUserId());

            assertCodeSaved();
        }

        // UTCID02
        @Test
        void sendRegistrationCode_previousCodeExists_shouldOverwriteOldCode() {
            givenUserFoundById();
            givenCustomer(false);
            VerificationCode oldCode = givenStoredCode("111111", now().plusMinutes(3));
            String oldHash = oldCode.getCodeHash();

            emailVerificationService.sendRegistrationCode(user.getUserId());

            assertThat(assertCodeSaved()).isSameAs(oldCode);
            assertThat(oldCode.getCodeHash()).isNotEqualTo(oldHash);
        }

        // UTCID03
        @Test
        void sendRegistrationCode_userNotFound_shouldDoNothing() {
            UUID unknownUserId = UUID.randomUUID();
            when(userRepository.findById(unknownUserId)).thenReturn(Optional.empty());

            emailVerificationService.sendRegistrationCode(unknownUserId);

            assertNoCodeSent();
        }

        // UTCID04
        @Test
        void sendRegistrationCode_customerAlreadyConfirmed_shouldDoNothing() {
            givenUserFoundById();
            givenCustomer(true);

            emailVerificationService.sendRegistrationCode(user.getUserId());

            assertNoCodeSent();
        }

        // UTCID05
        @Test
        void sendRegistrationCode_noCustomerRecord_shouldDoNothing() {
            givenUserFoundById();
            when(customerRepository.findByUserId(user.getUserId())).thenReturn(Optional.empty());

            emailVerificationService.sendRegistrationCode(user.getUserId());

            assertNoCodeSent();
        }

        // UTCID06
        @Test
        void sendRegistrationCode_mailServerFails_shouldThrowDeliveryFailed() {
            givenUserFoundById();
            givenCustomer(false);
            givenNoStoredCode();
            givenMailServerFails();

            assertAppException(() -> emailVerificationService.sendRegistrationCode(user.getUserId()),
                    IdentityErrorCode.VERIFICATION_EMAIL_DELIVERY_FAILED);
        }
    }

    // ================= verify =================
    @Nested
    class Verify {

        private void assertVerifiedSuccessfully(MessageResponse response) {
            assertThat(response.message()).isEqualTo("Email verified successfully");
            assertThat(customer.isConfirmed()).isTrue();
            assertThat(user.getUpdatedAt()).isNotNull();
            verify(customerRepository).save(customer);
            verify(userRepository).save(user);
        }

        // UTCID01
        @Test
        void verify_correctCode_shouldConfirmCustomer() {
            givenUserFoundByEmail();
            givenCustomer(false);
            VerificationCode stored = givenStoredCode(CODE, now().plusMinutes(5));

            MessageResponse response = emailVerificationService.verify(EMAIL, CODE);

            assertVerifiedSuccessfully(response);
            verify(verificationCodeRepository).delete(stored);
            verify(eventPublisher).publishEvent(new EmailVerifiedEvent(user.getUserId(), customer.getId()));
        }

        // UTCID02
        @Test
        void verify_emailWithSpacesAndUppercase_shouldNormalizeAndConfirm() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().plusMinutes(5));

            MessageResponse response = emailVerificationService.verify("  AN@Example.com ", CODE);

            assertVerifiedSuccessfully(response);
        }

        // UTCID03
        @Test
        void verify_customerAlreadyConfirmed_shouldReturnAlreadyVerified() {
            givenUserFoundByEmail();
            givenCustomer(true);

            MessageResponse response = emailVerificationService.verify(EMAIL, CODE);

            assertThat(response.message()).isEqualTo("Email has already been verified");
            verify(verificationCodeRepository, never()).findByUserUserIdAndPurpose(any(), any());
            verify(customerRepository, never()).save(any());
            verifyNoInteractions(eventPublisher);
        }

        // UTCID04
        @Test
        void verify_emailNotRegistered_shouldThrowInvalidCode() {
            when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

            assertAppException(() -> emailVerificationService.verify("ghost@example.com", CODE),
                    IdentityErrorCode.INVALID_VERIFICATION_CODE);
        }

        // UTCID05
        @Test
        void verify_noCustomerRecord_shouldThrowInvalidCode() {
            givenUserFoundByEmail();
            when(customerRepository.findByUserId(user.getUserId())).thenReturn(Optional.empty());

            assertAppException(() -> emailVerificationService.verify(EMAIL, CODE),
                    IdentityErrorCode.INVALID_VERIFICATION_CODE);
        }

        // UTCID06
        @Test
        void verify_noStoredCode_shouldThrowInvalidCode() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenNoStoredCode();

            assertAppException(() -> emailVerificationService.verify(EMAIL, CODE),
                    IdentityErrorCode.INVALID_VERIFICATION_CODE);
        }

        // UTCID07
        @Test
        void verify_wrongCode_shouldThrowInvalidCodeAndKeepCustomerUnconfirmed() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().plusMinutes(5));

            assertAppException(() -> emailVerificationService.verify(EMAIL, "654321"),
                    IdentityErrorCode.INVALID_VERIFICATION_CODE);
            assertThat(customer.isConfirmed()).isFalse();
            verify(verificationCodeRepository, never()).delete(any());
        }

        // UTCID08
        @Test
        void verify_codeExpired5MinutesAgo_shouldThrowInvalidCode() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().minusMinutes(5));

            assertAppException(() -> emailVerificationService.verify(EMAIL, CODE),
                    IdentityErrorCode.INVALID_VERIFICATION_CODE);
            assertThat(customer.isConfirmed()).isFalse();
        }

        // UTCID09
        @Test
        void verify_codeExpiresIn3Seconds_shouldConfirmCustomer() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().plusSeconds(3));

            MessageResponse response = emailVerificationService.verify(EMAIL, CODE);

            assertThat(response.message()).isEqualTo("Email verified successfully");
        }

        // UTCID10
        @Test
        void verify_codeExpired1SecondAgo_shouldThrowInvalidCode() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().minusSeconds(1));

            assertAppException(() -> emailVerificationService.verify(EMAIL, CODE),
                    IdentityErrorCode.INVALID_VERIFICATION_CODE);
        }

        // UTCID11
        @Test
        void verify_10thAttemptIn15Minutes_shouldStillBeAllowed() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().plusMinutes(5));
            for (int attempt = 1; attempt <= 9; attempt++) {
                assertAppException(() -> emailVerificationService.verify(EMAIL, "000000"),
                        IdentityErrorCode.INVALID_VERIFICATION_CODE);
            }

            MessageResponse response = emailVerificationService.verify(EMAIL, CODE);

            assertThat(response.message()).isEqualTo("Email verified successfully");
        }

        // UTCID12
        @Test
        void verify_11thAttemptIn15Minutes_shouldThrowRateLimitExceeded() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenStoredCode(CODE, now().plusMinutes(5));
            for (int attempt = 1; attempt <= 10; attempt++) {
                assertAppException(() -> emailVerificationService.verify(EMAIL, "000000"),
                        IdentityErrorCode.INVALID_VERIFICATION_CODE);
            }

            assertAppException(() -> emailVerificationService.verify(EMAIL, CODE),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
            assertThat(customer.isConfirmed()).isFalse();
        }
    }

    // ================= resend =================
    @Nested
    class Resend {

        // UTCID01
        @Test
        void resend_unconfirmedCustomer_shouldSendNewCode() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenNoStoredCode();

            MessageResponse response = emailVerificationService.resend(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_RESEND_MESSAGE);
            assertCodeSaved();
        }

        // UTCID02
        @Test
        void resend_emailWithSpacesAndUppercase_shouldNormalizeAndSendNewCode() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenNoStoredCode();

            MessageResponse response = emailVerificationService.resend("  AN@Example.COM ");

            assertThat(response.message()).isEqualTo(GENERIC_RESEND_MESSAGE);
            assertCodeSaved();
        }

        // UTCID03
        @Test
        void resend_emailNotRegistered_shouldReturnGenericMessageWithoutSending() {
            when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

            MessageResponse response = emailVerificationService.resend("ghost@example.com");

            assertThat(response.message()).isEqualTo(GENERIC_RESEND_MESSAGE);
            assertNoCodeSent();
        }

        // UTCID04
        @Test
        void resend_customerAlreadyConfirmed_shouldReturnGenericMessageWithoutSending() {
            givenUserFoundByEmail();
            givenCustomer(true);

            MessageResponse response = emailVerificationService.resend(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_RESEND_MESSAGE);
            assertNoCodeSent();
        }

        // UTCID05
        @Test
        void resend_mailServerFails_shouldThrowDeliveryFailed() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenNoStoredCode();
            givenMailServerFails();

            assertAppException(() -> emailVerificationService.resend(EMAIL),
                    IdentityErrorCode.VERIFICATION_EMAIL_DELIVERY_FAILED);
        }

        // UTCID06
        @Test
        void resend_3rdRequestInOneHour_shouldStillSendCode() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenNoStoredCode();
            emailVerificationService.resend(EMAIL);
            emailVerificationService.resend(EMAIL);

            MessageResponse response = emailVerificationService.resend(EMAIL);

            assertThat(response.message()).isEqualTo(GENERIC_RESEND_MESSAGE);
            verify(emailTemplateService, times(3)).send(anyString(), anyString(), anyString(), anyString(), anyMap());
        }

        // UTCID07
        @Test
        void resend_4thRequestInOneHour_shouldThrowRateLimitExceeded() {
            givenUserFoundByEmail();
            givenCustomer(false);
            givenNoStoredCode();
            for (int request = 1; request <= 3; request++) {
                emailVerificationService.resend(EMAIL);
            }

            assertAppException(() -> emailVerificationService.resend(EMAIL),
                    IdentityErrorCode.RATE_LIMIT_EXCEEDED);
            verify(emailTemplateService, times(3)).send(anyString(), anyString(), anyString(), anyString(), anyMap());
        }
    }
}
