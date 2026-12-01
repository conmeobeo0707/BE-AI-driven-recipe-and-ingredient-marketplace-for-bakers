package com.manhnv.capstonebakerai.customer.service;

import com.manhnv.capstonebakerai.customer.dto.response.AdminCustomerResponse;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit test cases for AdminCustomerServiceImpl.getCustomers (admin views every customer account).
 * UTCID numbers match sheet "GetCustomersForAdmin" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class AdminCustomerServiceImplTest {

    @Mock CustomerRepository customerRepository;

    @InjectMocks AdminCustomerServiceImpl service;

    private static Customer customer(User user, SkillLevel skillLevel, boolean confirmed) {
        Customer customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setUser(user);
        customer.setSkillLevel(skillLevel);
        customer.setConfirmed(confirmed);
        return customer;
    }

    // UTCID01
    @Test
    void getCustomers_fullProfiles_shouldMapEveryFieldInRepositoryOrder() {
        LocalDateTime created = LocalDateTime.of(2026, 11, 20, 8, 30);
        LocalDateTime updated = LocalDateTime.of(2026, 11, 24, 9, 0);
        User an = User.builder().userId(UUID.randomUUID()).fullName("Nguyen Van An").email("an@example.com")
                .role(Role.CUSTOMER).status(UserStatus.ACTIVE).phone("0901234567").address("12 Le Loi, Q1")
                .bod("2002-05-21").gender("MALE").avatarUrl("https://cdn.bakerai.vn/avatars/an.png")
                .createdAt(created).updatedAt(updated).build();
        User binh = User.builder().userId(UUID.randomUUID()).fullName("Tran Thi Binh").email("binh@example.com")
                .role(Role.CUSTOMER).status(UserStatus.BLOCKED).createdAt(created.minusDays(3)).build();
        Customer newest = customer(an, SkillLevel.INTERMEDIATE, true);
        Customer older = customer(binh, SkillLevel.BEGINNER, true);
        when(customerRepository.findAllWithUserOrderByCreatedAtDesc()).thenReturn(List.of(newest, older));

        List<AdminCustomerResponse> result = service.getCustomers();

        assertThat(result).extracting(AdminCustomerResponse::email).containsExactly("an@example.com", "binh@example.com");
        assertThat(result.get(0)).isEqualTo(new AdminCustomerResponse(
                newest.getId(), an.getUserId(), "Nguyen Van An", "an@example.com", UserStatus.ACTIVE,
                "0901234567", "12 Le Loi, Q1", "2002-05-21", "MALE", "https://cdn.bakerai.vn/avatars/an.png",
                SkillLevel.INTERMEDIATE, true, created, updated));
        assertThat(result.get(1).status()).isEqualTo(UserStatus.BLOCKED);
    }

    // UTCID02
    @Test
    void getCustomers_newCustomerWithoutOptionalFields_shouldReturnNullsAndNotVerified() {
        User fresh = User.builder().userId(UUID.randomUUID()).fullName("Le Van Cuong").email("cuong@example.com")
                .role(Role.CUSTOMER).status(UserStatus.INACTIVE).build();
        when(customerRepository.findAllWithUserOrderByCreatedAtDesc()).thenReturn(List.of(customer(fresh, null, false)));

        AdminCustomerResponse response = service.getCustomers().get(0);

        assertThat(response.phone()).isNull();
        assertThat(response.address()).isNull();
        assertThat(response.dateOfBirth()).isNull();
        assertThat(response.gender()).isNull();
        assertThat(response.avatarUrl()).isNull();
        assertThat(response.skillLevel()).isNull();
        assertThat(response.emailVerified()).isFalse();
        assertThat(response.status()).isEqualTo(UserStatus.INACTIVE);
    }

    // UTCID03
    @Test
    void getCustomers_noCustomers_shouldReturnEmptyList() {
        when(customerRepository.findAllWithUserOrderByCreatedAtDesc()).thenReturn(List.of());

        assertThat(service.getCustomers()).isEmpty();
    }
}
