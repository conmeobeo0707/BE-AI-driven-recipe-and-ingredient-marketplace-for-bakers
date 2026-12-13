package com.manhnv.capstonebakerai.notification.listener;

import com.manhnv.capstonebakerai.notification.enums.NotificationRefType;
import com.manhnv.capstonebakerai.notification.service.NotificationService;
import com.manhnv.capstonebakerai.support.enums.RequestStatus;
import com.manhnv.capstonebakerai.support.event.SupportRequestCreatedEvent;
import com.manhnv.capstonebakerai.support.event.SupportRequestResolvedEvent;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationEventListenerTest {

    @Mock NotificationService notificationService;
    @Mock UserRepository userRepository;
    @InjectMocks NotificationEventListener listener;

    private final UUID requestId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final UUID customerUserId = UUID.randomUUID();

    // UTCID01
    @Test
    void onSupportRequestCreated_shouldNotifyManagers() {
        UUID managerId = UUID.randomUUID();
        User manager = mock(User.class);
        when(manager.getUserId()).thenReturn(managerId);
        when(userRepository.findByRoleInOrderByCreatedAtDescUserIdAsc(List.of(Role.MANAGER)))
                .thenReturn(List.of(manager));

        listener.onSupportRequestCreated(new SupportRequestCreatedEvent(requestId, "DH001"));

        verify(notificationService).createForUsers(eq(List.of(managerId)), anyString(),
                contains("DH001"), eq(NotificationRefType.SUPPORT_REQUEST), eq(requestId));
    }

    // UTCID02
    @Test
    void onSupportRequestCreated_noManager_shouldSkip() {
        when(userRepository.findByRoleInOrderByCreatedAtDescUserIdAsc(List.of(Role.MANAGER)))
                .thenReturn(List.of());

        listener.onSupportRequestCreated(new SupportRequestCreatedEvent(requestId, "DH001"));

        verifyNoInteractions(notificationService);
    }

    // UTCID01
    @Test
    void onSupportRequestResolved_completed_shouldNotifyCustomer() {
        listener.onSupportRequestResolved(new SupportRequestResolvedEvent(
                customerUserId, orderId, "DH001", RequestStatus.COMPLETED));

        verify(notificationService).create(eq(customerUserId), anyString(),
                contains("đã được xử lý"), eq(NotificationRefType.ORDER), eq(orderId));
    }

    // UTCID02
    @Test
    void onSupportRequestResolved_rejected_shouldNotifyCustomer() {
        listener.onSupportRequestResolved(new SupportRequestResolvedEvent(
                customerUserId, orderId, "DH001", RequestStatus.REJECTED));

        verify(notificationService).create(eq(customerUserId), anyString(),
                contains("đã bị từ chối"), eq(NotificationRefType.ORDER), eq(orderId));
    }
}