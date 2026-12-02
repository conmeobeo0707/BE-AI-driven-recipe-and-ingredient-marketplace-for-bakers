package com.manhnv.capstonebakerai.identity.event;

import com.manhnv.capstonebakerai.identity.service.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for UserRegisteredListener.onUserRegistered (send the verification code after registration).
 * UTCID numbers match sheet "OnUserRegistered" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class UserRegisteredListenerTest {

    @Mock EmailVerificationService emailVerificationService;

    @InjectMocks UserRegisteredListener listener;

    private final UUID userId = UUID.randomUUID();

    // UTCID01
    @Test
    void onUserRegistered_shouldSendRegistrationCodeToTheNewUser() {
        listener.onUserRegistered(new UserRegisteredEvent(userId));

        verify(emailVerificationService).sendRegistrationCode(userId);
    }

    // UTCID02
    @Test
    void onUserRegistered_mailFails_shouldSwallowTheError() {
        doThrow(new MailSendException("SMTP unavailable")).when(emailVerificationService).sendRegistrationCode(userId);

        assertThatCode(() -> listener.onUserRegistered(new UserRegisteredEvent(userId))).doesNotThrowAnyException();
        verify(emailVerificationService).sendRegistrationCode(userId);
    }
}
