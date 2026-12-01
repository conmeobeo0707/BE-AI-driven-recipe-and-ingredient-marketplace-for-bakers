package com.manhnv.capstonebakerai.customer.service;

import com.manhnv.capstonebakerai.customer.dto.response.AdminCustomerResponse;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.port.StaffAccountIdentityPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.user.exception.UserErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cases for AdminCustomerServiceImpl.getCustomers (admin views every customer account).
 * UTCID numbers match sheet "GetCustomersForAdmin" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class AdminCustomerServiceImplTest {

    @Mock CustomerRepository customerRepository;

    @Mock StaffAccountIdentityPort identityPort;

    @InjectMocks AdminCustomerServiceImpl service;

    private final Pageable firstPage = PageRequest.of(0, 20);

    @SuppressWarnings("unchecked")
    private void givenPage(List<Customer> customers) {
        when(customerRepository.findAll(any(Specification.class), eq(firstPage)))
                .thenReturn(new PageImpl<>(customers, firstPage, customers.size()));
    }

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
        givenPage(List.of(newest, older));

        List<AdminCustomerResponse> result = service.getCustomers(null, null, firstPage).getContent();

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
        givenPage(List.of(customer(fresh, null, false)));

        AdminCustomerResponse response = service.getCustomers(UserStatus.INACTIVE, " cuong ", firstPage).getContent().get(0);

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
    void getCustomers_noCustomers_shouldReturnEmptyPage() {
        givenPage(List.of());

        Page<AdminCustomerResponse> result = service.getCustomers(null, null, firstPage);

        assertThat(result).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    // UTCID04
    @Test
    void getCustomers_invalidPageRequest_shouldThrowInvalidPageRequest() {
        for (Pageable invalid : new Pageable[]{null, PageRequest.of(0, 101)}) {
            assertThatThrownBy(() -> service.getCustomers(null, null, invalid))
                    .isInstanceOf(AppException.class)
                    .extracting(exception -> ((AppException) exception).getErrorCode())
                    .isEqualTo(UserErrorCode.INVALID_PAGE_REQUEST);
        }
        verifyNoInteractions(customerRepository);
    }
}
