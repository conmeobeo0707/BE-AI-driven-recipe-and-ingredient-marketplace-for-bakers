package com.manhnv.capstonebakerai.identity.event;

import com.manhnv.capstonebakerai.identity.service.EmailTemplateService;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.event.StaffAccountCreatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for StaffAccountMailListener.onStaffAccountCreated (tell a new staff member how to set a password).
 * Code expiration = PT10M as in application.properties.
 * UTCID numbers match sheet "OnStaffAccountCreated" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class StaffAccountMailListenerTest {

    @Mock EmailTemplateService emailTemplateService;

    @InjectMocks StaffAccountMailListener listener;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(listener, "codeExpiration", Duration.ofMinutes(10));
    }

    private String sentPlainText(Map<String, String> expectedVariables, String email) {
        ArgumentCaptor<String> plainText = ArgumentCaptor.forClass(String.class);
        verify(emailTemplateService).send(eq(email), eq("Tài khoản CrumbTrail của bạn đã được tạo"),
                eq("staff-account-created.html"), plainText.capture(), eq(expectedVariables));
        return plainText.getValue();
    }

    // UTCID01
    @Test
    void onStaffAccountCreated_staff_shouldSendGuideWithNameEmailRoleAndExpiration() {
        listener.onStaffAccountCreated(
                new StaffAccountCreatedEvent(UUID.randomUUID(), "binh@bakerai.vn", "Tran Thi Binh", Role.STAFF));

        String text = sentPlainText(Map.of("fullName", "Tran Thi Binh", "email", "binh@bakerai.vn",
                "role", "STAFF", "expirationMinutes", "10"), "binh@bakerai.vn");
        assertThat(text)
                .startsWith("Xin chào Tran Thi Binh,")
                .contains("Email đăng nhập: binh@bakerai.vn")
                .contains("Vai trò: STAFF")
                .contains("Mã có hiệu lực trong 10 phút")
                .contains("Quên mật khẩu")
                .doesNotContain("Mật khẩu:");
    }

    // UTCID02
    @Test
    void onStaffAccountCreated_bakerStaff_shouldUseTheRoleName() {
        listener.onStaffAccountCreated(
                new StaffAccountCreatedEvent(UUID.randomUUID(), "cuong@bakerai.vn", "Le Van Cuong", Role.BAKER_STAFF));

        String text = sentPlainText(Map.of("fullName", "Le Van Cuong", "email", "cuong@bakerai.vn",
                "role", "BAKER_STAFF", "expirationMinutes", "10"), "cuong@bakerai.vn");
        assertThat(text).contains("Vai trò: BAKER_STAFF");
    }

    // UTCID03
    @Test
    void onStaffAccountCreated_mailFails_shouldSwallowTheError() {
        doThrow(new MailSendException("SMTP unavailable"))
                .when(emailTemplateService).send(anyString(), anyString(), anyString(), anyString(), anyMap());

        assertThatCode(() -> listener.onStaffAccountCreated(
                new StaffAccountCreatedEvent(UUID.randomUUID(), "binh@bakerai.vn", "Tran Thi Binh", Role.STAFF)))
                .doesNotThrowAnyException();
        verify(emailTemplateService).send(any(), any(), any(), any(), any());
    }
}
