package com.manhnv.capstonebakerai.identity.service;

import com.manhnv.capstonebakerai.identity.repository.RefreshTokenRepository;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for StaffAccountIdentityAdapter (credentials and sessions of staff accounts created by the admin).
 * UTCID numbers match sheets "InitializeStaffCredentials" and "RevokeStaffSessions" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class StaffAccountIdentityAdapterTest {

    @Mock PasswordEncoder passwordEncoder;
    @Mock RefreshTokenRepository refreshTokenRepository;

    @InjectMocks StaffAccountIdentityAdapter adapter;

    private User staff() {
        return User.builder().userId(UUID.randomUUID()).email("binh@bakerai.vn").role(Role.STAFF).build();
    }

    // ---------- InitializeStaffCredentials ----------

    // UTCID01
    @Test
    void initializeCredentials_shouldStoreHashOfUnsharedRandomPassword() {
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$hashedRandomPassword");
        User user = staff();

        adapter.initializeCredentials(user);

        ArgumentCaptor<String> raw = ArgumentCaptor.forClass(String.class);
        verify(passwordEncoder).encode(raw.capture());
        // 32 random bytes, URL-safe Base64 without padding = 43 characters
        assertThat(raw.getValue()).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(user.getPassword()).isEqualTo("$2a$10$hashedRandomPassword").isNotEqualTo(raw.getValue());
    }

    // UTCID02
    @Test
    void initializeCredentials_twoAccounts_shouldGetDifferentRandomPasswords() {
        when(passwordEncoder.encode(anyString())).thenAnswer(invocation -> "hash:" + invocation.getArgument(0));
        User first = staff();
        User second = staff();

        adapter.initializeCredentials(first);
        adapter.initializeCredentials(second);

        assertThat(first.getPassword()).isNotEqualTo(second.getPassword());
    }

    // ---------- RevokeStaffSessions ----------

    // UTCID01
    @Test
    void revokeActiveSessions_shouldRevokeEveryActiveRefreshTokenAtTheGivenTime() {
        User user = staff();
        LocalDateTime revokedAt = LocalDateTime.of(2026, 11, 25, 9, 0);

        adapter.revokeActiveSessions(user, revokedAt);

        verify(refreshTokenRepository).revokeAllActiveByUser(user, revokedAt);
        verifyNoInteractions(passwordEncoder);
    }
}
