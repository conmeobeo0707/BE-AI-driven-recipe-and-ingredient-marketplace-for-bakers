package com.manhnv.capstonebakerai.identity.event;

import com.manhnv.capstonebakerai.identity.service.EmailTemplateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for PasswordResetMailListener.onPasswordResetRequested (mail the password reset code).
 * Code expiration = PT10M as in application.properties.
 * UTCID numbers match sheet "OnPasswordResetRequested" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class PasswordResetMailListenerTest {

    @Mock EmailTemplateService emailTemplateService;

    @InjectMocks PasswordResetMailListener listener;

    private final PasswordResetRequestedEvent event =
            new PasswordResetRequestedEvent(UUID.randomUUID(), "an@example.com", "482913");

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(listener, "codeExpiration", Duration.ofMinutes(10));
    }

    // UTCID01
    @Test
    void onPasswordResetRequested_shouldSendCodeWithTemplateAndExpiration() {
        listener.onPasswordResetRequested(event);

        verify(emailTemplateService).send(
                "an@example.com",
                "Mã đặt lại mật khẩu CrumbTrail",
                "password-reset.html",
                "Mã đặt lại mật khẩu của bạn là 482913. Mã có hiệu lực trong 10 phút.",
                Map.of("code", "482913", "expirationMinutes", "10"));
    }

    // UTCID02
    @Test
    void onPasswordResetRequested_mailFails_shouldSwallowTheError() {
        doThrow(new MailSendException("SMTP unavailable"))
                .when(emailTemplateService).send(anyString(), anyString(), anyString(), anyString(), anyMap());

        assertThatCode(() -> listener.onPasswordResetRequested(event)).doesNotThrowAnyException();
        verify(emailTemplateService).send(any(), any(), any(), any(), any());
    }
}
