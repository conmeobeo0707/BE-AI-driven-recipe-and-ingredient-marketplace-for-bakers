package com.manhnv.capstonebakerai.loyalty.listener;

import com.manhnv.capstonebakerai.loyalty.service.LoyaltyService;
import com.manhnv.capstonebakerai.order.enums.OrderStatus;
import com.manhnv.capstonebakerai.order.event.OrderStatusChangedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for LoyaltyOrderListener.onOrderStatusChanged (earn points when an order is delivered).
 * UTCID numbers match sheet "OnOrderStatusChanged" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class LoyaltyOrderListenerTest {

    @Mock LoyaltyService loyaltyService;

    @InjectMocks LoyaltyOrderListener listener;

    private final UUID orderId = UUID.randomUUID();

    private OrderStatusChangedEvent event(OrderStatus newStatus) {
        return new OrderStatusChangedEvent(orderId, "ORD-001", UUID.randomUUID(), newStatus, false);
    }

    // UTCID01
    @Test
    void onOrderStatusChanged_delivered_shouldHandleDeliveredOrder() {
        listener.onOrderStatusChanged(event(OrderStatus.DELIVERED));

        verify(loyaltyService).handleOrderDelivered(orderId);
    }

    // UTCID02
    @Test
    void onOrderStatusChanged_shipping_shouldDoNothing() {
        listener.onOrderStatusChanged(event(OrderStatus.SHIPPING));

        verifyNoInteractions(loyaltyService);
    }

    // UTCID03
    @Test
    void onOrderStatusChanged_cancelled_shouldDoNothing() {
        listener.onOrderStatusChanged(event(OrderStatus.CANCELLED));

        verifyNoInteractions(loyaltyService);
    }

    // UTCID04
    @Test
    void onOrderStatusChanged_handlingFails_shouldSwallowTheError() {
        doThrow(new IllegalStateException("database unavailable")).when(loyaltyService).handleOrderDelivered(orderId);

        assertThatCode(() -> listener.onOrderStatusChanged(event(OrderStatus.DELIVERED))).doesNotThrowAnyException();
        verify(loyaltyService).handleOrderDelivered(orderId);
    }
}
