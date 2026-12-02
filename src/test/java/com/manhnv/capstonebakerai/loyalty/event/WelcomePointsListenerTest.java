package com.manhnv.capstonebakerai.loyalty.event;

import com.manhnv.capstonebakerai.identity.event.EmailVerifiedEvent;
import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for WelcomePointsListener.onEmailVerified (welcome points after the email is verified).
 * UTCID numbers match sheet "OnEmailVerified" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class WelcomePointsListenerTest {

    @Mock LoyaltyService loyaltyService;

    @InjectMocks WelcomePointsListener listener;

    private final UUID customerId = UUID.randomUUID();
    private final EmailVerifiedEvent event = new EmailVerifiedEvent(UUID.randomUUID(), customerId);

    // UTCID01
    @Test
    void onEmailVerified_shouldGrantWelcomePointsToTheCustomer() {
        when(loyaltyService.grantWelcomePoints(customerId)).thenReturn(true);

        listener.onEmailVerified(event);

        verify(loyaltyService).grantWelcomePoints(customerId);
    }

    // UTCID02
    @Test
    void onEmailVerified_grantFails_shouldSwallowTheError() {
        when(loyaltyService.grantWelcomePoints(customerId)).thenThrow(new IllegalStateException("database unavailable"));

        assertThatCode(() -> listener.onEmailVerified(event)).doesNotThrowAnyException();
        verify(loyaltyService).grantWelcomePoints(customerId);
    }
}
