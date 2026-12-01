package com.manhnv.capstonebakerai.identity.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.identity.dto.RegisterUserRequest;
import com.manhnv.capstonebakerai.identity.dto.RegisterUserResponse;
import com.manhnv.capstonebakerai.identity.event.UserRegisteredEvent;
import com.manhnv.capstonebakerai.identity.exception.IdentityErrorCode;
import com.manhnv.capstonebakerai.identity.mapper.UserMapper;
import com.manhnv.capstonebakerai.identity.mapper.UserMapperImpl;
import com.manhnv.capstonebakerai.recommendation.event.CustomerProfileChangedEvent;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for RegistrationServiceImpl.register.
 * UTCID numbers match sheet "Register" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class RegistrationServiceImplTest {

    @Mock UserRepository userRepository;
    @Mock CustomerRepository customerRepository;
    @Mock ApplicationEventPublisher eventPublisher;
    @Spy UserMapper userMapper = new UserMapperImpl();
    @Spy PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @InjectMocks RegistrationServiceImpl registrationService;

    private final UUID userId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();

    private static RegisterUserRequest request(String fullName, String email, String password) {
        return new RegisterUserRequest(fullName, email, password, null, null, null, null);
    }

    private void stubSuccessfulSave() {
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setUserId(userId);
            return user;
        });
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(invocation -> {
            Customer customer = invocation.getArgument(0);
            customer.setId(customerId);
            return customer;
        });
    }

    private User savedUser() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private Customer savedCustomer() {
        ArgumentCaptor<Customer> captor = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    /** Shared confirmations of a successful registration. */
    private void assertRegistered(RegisterUserResponse response, String rawPassword) {
        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.role()).isEqualTo(Role.CUSTOMER);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);

        User user = savedUser();
        assertThat(user.getPassword()).isNotEqualTo(rawPassword);
        assertThat(passwordEncoder.matches(rawPassword, user.getPassword())).isTrue();

        Customer customer = savedCustomer();
        assertThat(customer.getUser()).isSameAs(user);
        assertThat(customer.isConfirmed()).isFalse();
        assertThat(customer.getSkillLevel()).isNull();

        verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customerId));
        verify(eventPublisher).publishEvent(new UserRegisteredEvent(userId));
    }

    private void assertEmailAlreadyExists(RegisterUserRequest request) {
        assertThatThrownBy(() -> registrationService.register(request))
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(IdentityErrorCode.EMAIL_ALREADY_EXISTS);
    }

    // UTCID01
    @Test
    void register_newEmailWithAllFields_shouldCreateCustomerAccount() {
        stubSuccessfulSave();
        RegisterUserRequest request = new RegisterUserRequest("Nguyen Van An", "an@example.com", "StrongPass123",
                "0901234567", "Ho Chi Minh City", "2002-05-21", "FEMALE");

        RegisterUserResponse response = registrationService.register(request);

        assertRegistered(response, "StrongPass123");
        assertThat(response.email()).isEqualTo("an@example.com");
        assertThat(response.phone()).isEqualTo("0901234567");
        assertThat(response.address()).isEqualTo("Ho Chi Minh City");
        assertThat(response.dateOfBirth()).isEqualTo("2002-05-21");
        assertThat(response.gender()).isEqualTo("FEMALE");
    }

    // UTCID02
    @Test
    void register_emailWithSpacesAndUppercase_shouldNormalizeEmailAndTrimName() {
        stubSuccessfulSave();

        RegisterUserResponse response = registrationService.register(
                request("  Nguyen Van An  ", "  An@Example.COM  ", "StrongPass123"));

        assertRegistered(response, "StrongPass123");
        verify(userRepository).existsByEmailIgnoreCase("an@example.com");
        assertThat(response.email()).isEqualTo("an@example.com");
        assertThat(response.fullName()).isEqualTo("Nguyen Van An");
    }

    // UTCID03
    @Test
    void register_optionalFieldsNull_shouldReturnNullOptionalFields() {
        stubSuccessfulSave();

        RegisterUserResponse response = registrationService.register(
                request("Nguyen Van An", "an@example.com", "StrongPass123"));

        assertRegistered(response, "StrongPass123");
        assertThat(response.phone()).isNull();
        assertThat(response.address()).isNull();
        assertThat(response.dateOfBirth()).isNull();
        assertThat(response.gender()).isNull();
    }

    // UTCID04
    @Test
    void register_passwordMinLength8_shouldRegister() {
        stubSuccessfulSave();

        RegisterUserResponse response = registrationService.register(
                request("Nguyen Van An", "an@example.com", "Pass1234"));

        assertRegistered(response, "Pass1234");
    }

    // UTCID05
    @Test
    void register_passwordMaxLength72Ascii_shouldRegister() {
        stubSuccessfulSave();
        String password = "A".repeat(72);

        RegisterUserResponse response = registrationService.register(
                request("Nguyen Van An", "an@example.com", password));

        assertRegistered(response, password);
    }

    // UTCID06
    @Test
    void register_fullNameMaxLength100_shouldKeepFullName() {
        stubSuccessfulSave();
        String fullName = "N".repeat(100);

        RegisterUserResponse response = registrationService.register(
                request(fullName, "an@example.com", "StrongPass123"));

        assertRegistered(response, "StrongPass123");
        assertThat(response.fullName()).isEqualTo(fullName);
    }

    // UTCID07
    @Test
    void register_emailAlreadyRegistered_shouldThrowEmailAlreadyExists() {
        when(userRepository.existsByEmailIgnoreCase("an@example.com")).thenReturn(true);

        assertEmailAlreadyExists(request("Nguyen Van An", "an@example.com", "StrongPass123"));

        verify(userRepository, never()).saveAndFlush(any());
        verify(customerRepository, never()).saveAndFlush(any());
        verifyNoInteractions(eventPublisher);
    }

    // UTCID08
    @Test
    void register_registeredEmailInDifferentCase_shouldThrowEmailAlreadyExists() {
        when(userRepository.existsByEmailIgnoreCase("an@example.com")).thenReturn(true);

        assertEmailAlreadyExists(request("Nguyen Van An", "  AN@EXAMPLE.COM ", "StrongPass123"));

        verify(userRepository, never()).saveAndFlush(any());
    }

    // UTCID09
    @Test
    void register_concurrentInsertSameEmail_shouldThrowEmailAlreadyExists() {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate email"));

        assertEmailAlreadyExists(request("Nguyen Van An", "an@example.com", "StrongPass123"));

        verify(customerRepository, never()).saveAndFlush(any());
        verifyNoInteractions(eventPublisher);
    }

    // UTCID10
    // DF-REG-01 (fixed): 72 characters with Vietnamese accents are more than 72 bytes, which BCrypt cannot hash.
    @Test
    void register_password72VietnameseCharacters_shouldThrowPasswordTooLong() {
        String password = ("Mậtkhẩu".repeat(11)).substring(0, 72);
        assertThat(password).hasSize(72);

        assertThatThrownBy(() -> registrationService.register(request("Nguyen Van An", "an@example.com", password)))
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(IdentityErrorCode.PASSWORD_TOO_LONG);
        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(eventPublisher);
    }
}
