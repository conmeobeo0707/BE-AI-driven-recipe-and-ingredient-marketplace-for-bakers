package com.manhnv.capstonebakerai.user.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.user.dto.CreateStaffAccountRequest;
import com.manhnv.capstonebakerai.user.dto.StaffAccountResponse;
import com.manhnv.capstonebakerai.user.dto.UpdateAccountStatusRequest;
import com.manhnv.capstonebakerai.user.dto.UpdateStaffAccountRequest;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.event.StaffAccountCreatedEvent;
import com.manhnv.capstonebakerai.user.exception.UserErrorCode;
import com.manhnv.capstonebakerai.user.port.StaffAccountIdentityPort;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for AdminAccountServiceImpl (admin manages STAFF / MANAGER / BAKER_STAFF accounts).
 * UTCID numbers match sheets "CreateStaffAccount", "GetStaffAccounts", "GetStaffAccount",
 * "UpdateStaffAccount" and "UpdateAccountStatus" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class AdminAccountServiceImplTest {

    private static final Set<Role> MANAGED_ROLES = Set.of(Role.STAFF, Role.MANAGER, Role.BAKER_STAFF);
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 10, 8, 0);

    @Mock UserRepository userRepository;
    @Mock StaffAccountIdentityPort identityPort;
    @Mock ApplicationEventPublisher eventPublisher;

    @InjectMocks AdminAccountServiceImpl adminAccountService;

    // ---------- helpers ----------

    private static void assertAppException(ThrowingCallable call, UserErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    private static User account(Role role, UserStatus status) {
        return User.builder()
                .userId(UUID.randomUUID())
                .fullName("Tran Thi Binh")
                .email("binh@bakerai.vn")
                .role(role)
                .status(status)
                .phone("0901234567")
                .address("12 Le Loi, District 1")
                .bod("1998-05-20")
                .gender("FEMALE")
                .createdAt(CREATED_AT)
                .updatedAt(CREATED_AT)
                .build();
    }

    private void givenAccount(User user) {
        when(userRepository.findById(user.getUserId())).thenReturn(Optional.of(user));
    }

    private void givenSaveReturnsArgument() {
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ================= create =================
    @Nested
    class Create {

        private CreateStaffAccountRequest request(String fullName, String email, Role role) {
            return new CreateStaffAccountRequest(fullName, email, role, null, null, null, null);
        }

        private void givenSaveAssignsId(UUID id) {
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
                User user = invocation.getArgument(0);
                user.setUserId(id);
                return user;
            });
        }

        private void assertNothingCreated() {
            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(identityPort, eventPublisher);
        }

        private DataIntegrityViolationException integrityViolation(String sqlState) {
            return new DataIntegrityViolationException("constraint violated",
                    new SQLException("constraint violated", sqlState));
        }

        // UTCID01
        @Test
        void create_staffWithAllFields_shouldCreateActiveAccountAndPublishEvent() {
            UUID id = UUID.randomUUID();
            givenSaveAssignsId(id);
            CreateStaffAccountRequest request = new CreateStaffAccountRequest("Tran Thi Binh", "binh@bakerai.vn",
                    Role.STAFF, "0901234567", "Ho Chi Minh City", "1998-03-12", "FEMALE");

            StaffAccountResponse response = adminAccountService.create(request);

            assertThat(response.id()).isEqualTo(id);
            assertThat(response.fullName()).isEqualTo("Tran Thi Binh");
            assertThat(response.email()).isEqualTo("binh@bakerai.vn");
            assertThat(response.role()).isEqualTo(Role.STAFF);
            assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
            assertThat(response.phone()).isEqualTo("0901234567");
            assertThat(response.address()).isEqualTo("Ho Chi Minh City");
            assertThat(response.dateOfBirth()).isEqualTo("1998-03-12");
            assertThat(response.gender()).isEqualTo("FEMALE");
            assertThat(response.avatarUrl()).isNull();
            assertThat(response.createdAt()).isNotNull().isEqualTo(response.updatedAt());

            InOrder order = inOrder(identityPort, userRepository, eventPublisher);
            order.verify(identityPort).initializeCredentials(any(User.class));
            order.verify(userRepository).saveAndFlush(any(User.class));
            order.verify(eventPublisher).publishEvent(
                    new StaffAccountCreatedEvent(id, "binh@bakerai.vn", "Tran Thi Binh", Role.STAFF));
        }

        // UTCID02
        @Test
        void create_managerAccount_shouldCreate() {
            givenSaveAssignsId(UUID.randomUUID());

            StaffAccountResponse response = adminAccountService.create(request("Le Van Cuong", "cuong@bakerai.vn", Role.MANAGER));

            assertThat(response.role()).isEqualTo(Role.MANAGER);
            assertThat(response.phone()).isNull();
        }

        // UTCID03
        @Test
        void create_bakerStaffAccount_shouldCreate() {
            givenSaveAssignsId(UUID.randomUUID());

            StaffAccountResponse response = adminAccountService.create(request("Pham Van Dung", "dung@bakerai.vn", Role.BAKER_STAFF));

            assertThat(response.role()).isEqualTo(Role.BAKER_STAFF);
        }

        // UTCID04
        @Test
        void create_emailWithSpacesAndUppercase_shouldNormalizeEmailAndTrimName() {
            givenSaveAssignsId(UUID.randomUUID());

            StaffAccountResponse response = adminAccountService.create(
                    request("  Tran Thi Binh  ", "  Binh@BakerAI.VN ", Role.STAFF));

            verify(userRepository).existsByEmailIgnoreCase("binh@bakerai.vn");
            assertThat(response.email()).isEqualTo("binh@bakerai.vn");
            assertThat(response.fullName()).isEqualTo("Tran Thi Binh");
        }

        // UTCID05
        @Test
        void create_adminRole_shouldThrowInvalidStaffRole() {
            assertAppException(() -> adminAccountService.create(request("Admin", "admin2@bakerai.vn", Role.ADMIN)),
                    UserErrorCode.INVALID_STAFF_ROLE);
            verify(userRepository, never()).existsByEmailIgnoreCase(anyString());
            assertNothingCreated();
        }

        // UTCID06
        @Test
        void create_customerRole_shouldThrowInvalidStaffRole() {
            assertAppException(() -> adminAccountService.create(request("Khach", "khach@bakerai.vn", Role.CUSTOMER)),
                    UserErrorCode.INVALID_STAFF_ROLE);
            assertNothingCreated();
        }

        // UTCID07
        @Test
        void create_nullRole_shouldThrowInvalidStaffRole() {
            assertAppException(() -> adminAccountService.create(request("Tran Thi Binh", "binh@bakerai.vn", null)),
                    UserErrorCode.INVALID_STAFF_ROLE);
            assertNothingCreated();
        }

        // UTCID08
        @Test
        void create_emailAlreadyRegistered_shouldThrowEmailAlreadyExists() {
            when(userRepository.existsByEmailIgnoreCase("binh@bakerai.vn")).thenReturn(true);

            assertAppException(() -> adminAccountService.create(request("Tran Thi Binh", "binh@bakerai.vn", Role.STAFF)),
                    UserErrorCode.EMAIL_ALREADY_EXISTS);
            assertNothingCreated();
        }

        // UTCID09
        @Test
        void create_concurrentDuplicateEmail_shouldThrowEmailAlreadyExists() {
            when(userRepository.saveAndFlush(any(User.class))).thenThrow(integrityViolation("23505"));

            assertAppException(() -> adminAccountService.create(request("Tran Thi Binh", "binh@bakerai.vn", Role.STAFF)),
                    UserErrorCode.EMAIL_ALREADY_EXISTS);
            verifyNoInteractions(eventPublisher);
        }

        // UTCID10
        @Test
        void create_otherIntegrityViolation_shouldRethrowOriginalException() {
            DataIntegrityViolationException violation = integrityViolation("23502");
            when(userRepository.saveAndFlush(any(User.class))).thenThrow(violation);

            assertThatThrownBy(() -> adminAccountService.create(request("Tran Thi Binh", "binh@bakerai.vn", Role.STAFF)))
                    .isSameAs(violation);
            verifyNoInteractions(eventPublisher);
        }
    }

    // ================= getAccounts =================
    @Nested
    class GetAccounts {

        private final Pageable firstPage = PageRequest.of(0, 20);

        @SuppressWarnings("unchecked")
        private void givenPage(List<User> users) {
            when(userRepository.findAll(any(Specification.class), eq(firstPage)))
                    .thenReturn(new PageImpl<>(users, firstPage, users.size()));
        }

        // UTCID01
        @Test
        void getAccounts_noFilters_shouldReturnRepositoryPageInOrder() {
            User newer = account(Role.MANAGER, UserStatus.ACTIVE);
            User older = account(Role.STAFF, UserStatus.BLOCKED);
            givenPage(List.of(newer, older));

            Page<StaffAccountResponse> responses = adminAccountService.getAccounts(null, null, null, firstPage);

            assertThat(responses.getContent()).extracting(StaffAccountResponse::id)
                    .containsExactly(newer.getUserId(), older.getUserId());
            assertThat(responses.getTotalElements()).isEqualTo(2);
        }

        // UTCID02
        @Test
        void getAccounts_statusRoleAndSearchFilters_shouldMapResult() {
            User active = account(Role.BAKER_STAFF, UserStatus.ACTIVE);
            givenPage(List.of(active));

            Page<StaffAccountResponse> responses =
                    adminAccountService.getAccounts(UserStatus.ACTIVE, Role.BAKER_STAFF, "  binh ", firstPage);

            assertThat(responses.getContent()).singleElement()
                    .satisfies(response -> assertThat(response.status()).isEqualTo(UserStatus.ACTIVE));
        }

        // UTCID03
        @Test
        void getAccounts_unmanagedRoleFilter_shouldThrowInvalidStaffRole() {
            assertAppException(() -> adminAccountService.getAccounts(null, Role.CUSTOMER, null, firstPage),
                    UserErrorCode.INVALID_STAFF_ROLE);
            verifyNoInteractions(userRepository);
        }

        // UTCID04
        @Test
        void getAccounts_invalidPageSize_shouldThrowInvalidPageRequest() {
            assertAppException(() -> adminAccountService.getAccounts(null, null, null, PageRequest.of(0, 101)),
                    UserErrorCode.INVALID_PAGE_REQUEST);
            assertAppException(() -> adminAccountService.getAccounts(null, null, null, null),
                    UserErrorCode.INVALID_PAGE_REQUEST);
            verifyNoInteractions(userRepository);
        }

        // UTCID05
        @Test
        void getAccounts_noAccounts_shouldReturnEmptyPage() {
            givenPage(List.of());

            assertThat(adminAccountService.getAccounts(null, null, null, firstPage)).isEmpty();
        }
    }

    // ================= getAccount =================
    @Nested
    class GetAccount {

        // UTCID01
        @Test
        void getAccount_staffAccount_shouldReturnAccount() {
            User staff = account(Role.STAFF, UserStatus.ACTIVE);
            givenAccount(staff);

            StaffAccountResponse response = adminAccountService.getAccount(staff.getUserId());

            assertThat(response.id()).isEqualTo(staff.getUserId());
            assertThat(response.email()).isEqualTo("binh@bakerai.vn");
            assertThat(response.role()).isEqualTo(Role.STAFF);
        }

        // UTCID02
        @Test
        void getAccount_managerAccount_shouldReturnAccount() {
            User manager = account(Role.MANAGER, UserStatus.INACTIVE);
            givenAccount(manager);

            assertThat(adminAccountService.getAccount(manager.getUserId()).status()).isEqualTo(UserStatus.INACTIVE);
        }

        // UTCID03
        @Test
        void getAccount_unknownId_shouldThrowAccountNotFound() {
            UUID unknown = UUID.randomUUID();
            when(userRepository.findById(unknown)).thenReturn(Optional.empty());

            assertAppException(() -> adminAccountService.getAccount(unknown), UserErrorCode.ACCOUNT_NOT_FOUND);
        }

        // UTCID04
        @Test
        void getAccount_customerAccount_shouldThrowAccountNotFound() {
            User customer = account(Role.CUSTOMER, UserStatus.ACTIVE);
            givenAccount(customer);

            assertAppException(() -> adminAccountService.getAccount(customer.getUserId()), UserErrorCode.ACCOUNT_NOT_FOUND);
        }

        // UTCID05
        @Test
        void getAccount_adminAccount_shouldThrowAccountNotFound() {
            User admin = account(Role.ADMIN, UserStatus.ACTIVE);
            givenAccount(admin);

            assertAppException(() -> adminAccountService.getAccount(admin.getUserId()), UserErrorCode.ACCOUNT_NOT_FOUND);
        }
    }

    // ================= update =================
    @Nested
    class Update {

        /** Address, date of birth and gender come from the staff's own profile; the admin update never changes them. */
        private void assertPersonalFieldsKept(StaffAccountResponse response) {
            assertThat(response.address()).isEqualTo("12 Le Loi, District 1");
            assertThat(response.dateOfBirth()).isEqualTo("1998-05-20");
            assertThat(response.gender()).isEqualTo("FEMALE");
        }

        private UpdateStaffAccountRequest request(String fullName, Role role, String phone) {
            return new UpdateStaffAccountRequest(fullName, role, phone);
        }

        // UTCID01
        @Test
        void update_sameRole_shouldSaveWithoutRevokingSessions() {
            User staff = account(Role.STAFF, UserStatus.ACTIVE);
            givenAccount(staff);
            givenSaveReturnsArgument();

            StaffAccountResponse response = adminAccountService.update(staff.getUserId(),
                    request("  Tran Thi Binh Moi  ", Role.STAFF, "0912345678"));

            assertThat(response.fullName()).isEqualTo("Tran Thi Binh Moi");
            assertThat(response.phone()).isEqualTo("0912345678");
            assertPersonalFieldsKept(response);
            assertThat(response.updatedAt()).isAfter(CREATED_AT);
            verify(userRepository).saveAndFlush(staff);
            verifyNoInteractions(identityPort);
        }

        // UTCID02
        @Test
        void update_roleChanged_shouldRevokeActiveSessions() {
            User staff = account(Role.STAFF, UserStatus.ACTIVE);
            givenAccount(staff);
            givenSaveReturnsArgument();

            StaffAccountResponse response = adminAccountService.update(staff.getUserId(),
                    request("Tran Thi Binh", Role.MANAGER, "0901234567"));

            assertThat(response.role()).isEqualTo(Role.MANAGER);
            verify(identityPort).revokeActiveSessions(staff, staff.getUpdatedAt());
        }

        // UTCID03
        @Test
        void update_phoneNull_shouldClearPhoneAndKeepPersonalFields() {
            User staff = account(Role.BAKER_STAFF, UserStatus.ACTIVE);
            givenAccount(staff);
            givenSaveReturnsArgument();

            StaffAccountResponse response = adminAccountService.update(staff.getUserId(),
                    new UpdateStaffAccountRequest("Tran Thi Binh", Role.BAKER_STAFF, null));

            assertThat(response.phone()).isNull();
            assertPersonalFieldsKept(response);
        }

        // UTCID04
        @Test
        void update_newRoleAdmin_shouldThrowInvalidStaffRole() {
            UUID id = UUID.randomUUID();

            assertAppException(() -> adminAccountService.update(id, request("Tran Thi Binh", Role.ADMIN, null)),
                    UserErrorCode.INVALID_STAFF_ROLE);
            verifyNoInteractions(userRepository, identityPort);
        }

        // UTCID05
        @Test
        void update_newRoleCustomer_shouldThrowInvalidStaffRole() {
            UUID id = UUID.randomUUID();

            assertAppException(() -> adminAccountService.update(id, request("Tran Thi Binh", Role.CUSTOMER, null)),
                    UserErrorCode.INVALID_STAFF_ROLE);
            verifyNoInteractions(userRepository, identityPort);
        }

        // UTCID06
        @Test
        void update_unknownId_shouldThrowAccountNotFound() {
            UUID unknown = UUID.randomUUID();
            when(userRepository.findById(unknown)).thenReturn(Optional.empty());

            assertAppException(() -> adminAccountService.update(unknown, request("Tran Thi Binh", Role.STAFF, null)),
                    UserErrorCode.ACCOUNT_NOT_FOUND);
            verify(userRepository, never()).saveAndFlush(any());
        }

        // UTCID07
        @Test
        void update_customerAccount_shouldThrowAccountNotFoundAndKeepData() {
            User customer = account(Role.CUSTOMER, UserStatus.ACTIVE);
            givenAccount(customer);

            assertAppException(() -> adminAccountService.update(customer.getUserId(), request("Hacked", Role.STAFF, null)),
                    UserErrorCode.ACCOUNT_NOT_FOUND);
            assertThat(customer.getFullName()).isEqualTo("Tran Thi Binh");
            assertThat(customer.getRole()).isEqualTo(Role.CUSTOMER);
            verify(userRepository, never()).saveAndFlush(any());
        }
    }

    // ================= updateStatus =================
    @Nested
    class UpdateStatus {

        // UTCID01
        @Test
        void updateStatus_activeToBlocked_shouldSaveAndRevokeSessions() {
            User staff = account(Role.STAFF, UserStatus.ACTIVE);
            givenAccount(staff);
            givenSaveReturnsArgument();

            StaffAccountResponse response = adminAccountService.updateStatus(staff.getUserId(),
                    new UpdateAccountStatusRequest(UserStatus.BLOCKED));

            assertThat(response.status()).isEqualTo(UserStatus.BLOCKED);
            assertThat(response.updatedAt()).isAfter(CREATED_AT);
            verify(identityPort).revokeActiveSessions(staff, staff.getUpdatedAt());
        }

        // UTCID02
        @Test
        void updateStatus_blockedToActive_shouldSaveAndRevokeSessions() {
            User staff = account(Role.MANAGER, UserStatus.BLOCKED);
            givenAccount(staff);
            givenSaveReturnsArgument();

            StaffAccountResponse response = adminAccountService.updateStatus(staff.getUserId(),
                    new UpdateAccountStatusRequest(UserStatus.ACTIVE));

            assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
            verify(identityPort).revokeActiveSessions(staff, staff.getUpdatedAt());
        }

        // UTCID03
        @Test
        void updateStatus_activeToInactive_shouldSaveAndRevokeSessions() {
            User staff = account(Role.BAKER_STAFF, UserStatus.ACTIVE);
            givenAccount(staff);
            givenSaveReturnsArgument();

            StaffAccountResponse response = adminAccountService.updateStatus(staff.getUserId(),
                    new UpdateAccountStatusRequest(UserStatus.INACTIVE));

            assertThat(response.status()).isEqualTo(UserStatus.INACTIVE);
            verify(identityPort).revokeActiveSessions(staff, staff.getUpdatedAt());
        }

        // UTCID04
        @Test
        void updateStatus_sameStatus_shouldReturnWithoutSaving() {
            User staff = account(Role.STAFF, UserStatus.ACTIVE);
            givenAccount(staff);

            StaffAccountResponse response = adminAccountService.updateStatus(staff.getUserId(),
                    new UpdateAccountStatusRequest(UserStatus.ACTIVE));

            assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
            assertThat(response.updatedAt()).isEqualTo(CREATED_AT);
            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(identityPort);
        }

        // UTCID05
        @Test
        void updateStatus_unknownId_shouldThrowAccountNotFound() {
            UUID unknown = UUID.randomUUID();
            when(userRepository.findById(unknown)).thenReturn(Optional.empty());

            assertAppException(() -> adminAccountService.updateStatus(unknown, new UpdateAccountStatusRequest(UserStatus.BLOCKED)),
                    UserErrorCode.ACCOUNT_NOT_FOUND);
            verifyNoInteractions(identityPort);
        }

        // UTCID06
        @Test
        void updateStatus_customerAccount_shouldThrowAccountNotFound() {
            User customer = account(Role.CUSTOMER, UserStatus.ACTIVE);
            givenAccount(customer);

            assertAppException(() -> adminAccountService.updateStatus(customer.getUserId(),
                    new UpdateAccountStatusRequest(UserStatus.BLOCKED)), UserErrorCode.ACCOUNT_NOT_FOUND);
            assertThat(customer.getStatus()).isEqualTo(UserStatus.ACTIVE);
            verifyNoInteractions(identityPort);
        }
    }
}
