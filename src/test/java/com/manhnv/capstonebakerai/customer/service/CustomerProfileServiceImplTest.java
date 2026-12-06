package com.manhnv.capstonebakerai.customer.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.customer.dto.request.UpdateCustomerHobbiesRequest;
import com.manhnv.capstonebakerai.customer.dto.request.UpdateCustomerProfileRequest;
import com.manhnv.capstonebakerai.customer.dto.response.CustomerProfileResponse;
import com.manhnv.capstonebakerai.customer.dto.response.CustomerPublicProfileResponse;
import com.manhnv.capstonebakerai.customer.entity.Customer;
import com.manhnv.capstonebakerai.customer.entity.CustomerHobby;
import com.manhnv.capstonebakerai.customer.enums.SkillLevel;
import com.manhnv.capstonebakerai.customer.exception.CustomerErrorCode;
import com.manhnv.capstonebakerai.customer.repository.CustomerHobbyRepository;
import com.manhnv.capstonebakerai.customer.repository.CustomerRepository;
import com.manhnv.capstonebakerai.hobby.dto.HobbyResponse;
import com.manhnv.capstonebakerai.hobby.service.HobbyService;
import com.manhnv.capstonebakerai.recommendation.event.CustomerProfileChangedEvent;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for CustomerProfileServiceImpl (skill level, hobbies, public profile).
 * UTCID numbers match sheets "GetCustomerProfile", "GetPublicProfile", "UpdateSkillLevel" and "UpdateHobbies"
 * in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class CustomerProfileServiceImplTest {

    @Mock CustomerRepository customerRepository;
    @Mock CustomerHobbyRepository customerHobbyRepository;
    @Mock HobbyService hobbyService;
    @Mock ApplicationEventPublisher eventPublisher;

    @InjectMocks CustomerProfileServiceImpl customerProfileService;

    private final UUID hobbyCake = UUID.randomUUID();
    private final UUID hobbyBread = UUID.randomUUID();
    private final UUID hobbyCookie = UUID.randomUUID();
    private User user;
    private Customer customer;

    @BeforeEach
    void setUp() {
        user = User.builder()
                .userId(UUID.randomUUID())
                .fullName("Nguyen Van An")
                .email("an@example.com")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .gender("MALE")
                .bod("2002-05-21")
                .avatarUrl("https://cdn.bakerai.vn/avatars/users/a.png")
                .build();
        customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setUser(user);
        customer.setSkillLevel(SkillLevel.INTERMEDIATE);
        customer.setConfirmed(true);
    }

    // ---------- helpers ----------

    private static void assertAppException(ThrowingCallable call, CustomerErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    private static HobbyResponse hobby(UUID id, String name) {
        return new HobbyResponse(id, name, name + " lovers", true);
    }

    private void givenCustomerFound() {
        when(customerRepository.findByUserId(user.getUserId())).thenReturn(Optional.of(customer));
    }

    private void givenNoCustomerProfile(UUID userId) {
        when(customerRepository.findByUserId(userId)).thenReturn(Optional.empty());
    }

    /** Stored hobby links of the customer and their resolved hobby details. */
    private void givenSelectedHobbies(UUID... hobbyIds) {
        List<CustomerHobby> links = java.util.Arrays.stream(hobbyIds)
                .map(hobbyId -> new CustomerHobby(customer.getId(), hobbyId))
                .toList();
        when(customerHobbyRepository.findAllByCustomerId(customer.getId())).thenReturn(links);
        List<HobbyResponse> hobbies = java.util.Arrays.stream(hobbyIds).map(id -> hobby(id, "Hobby " + id)).toList();
        when(hobbyService.getByIds(Set.of(hobbyIds))).thenReturn(hobbies);
    }

    // ================= getProfile =================
    @Nested
    class GetProfile {

        // UTCID01
        @Test
        void getProfile_customerWithHobbies_shouldReturnSkillVerificationAndHobbies() {
            givenCustomerFound();
            givenSelectedHobbies(hobbyCake, hobbyBread);

            CustomerProfileResponse response = customerProfileService.getProfile(user.getUserId());

            assertThat(response.customerId()).isEqualTo(customer.getId());
            assertThat(response.skillLevel()).isEqualTo(SkillLevel.INTERMEDIATE);
            assertThat(response.emailVerified()).isTrue();
            assertThat(response.hobbies()).extracting(HobbyResponse::id).containsExactlyInAnyOrder(hobbyCake, hobbyBread);
        }

        // UTCID02
        @Test
        void getProfile_newCustomerWithoutHobbies_shouldReturnEmptyHobbiesAndNullSkill() {
            customer.setSkillLevel(null);
            customer.setConfirmed(false);
            givenCustomerFound();
            givenSelectedHobbies();

            CustomerProfileResponse response = customerProfileService.getProfile(user.getUserId());

            assertThat(response.skillLevel()).isNull();
            assertThat(response.emailVerified()).isFalse();
            assertThat(response.hobbies()).isEmpty();
        }

        // UTCID03
        @Test
        void getProfile_userWithoutCustomerProfile_shouldThrowProfileNotFound() {
            UUID staffUserId = UUID.randomUUID();
            givenNoCustomerProfile(staffUserId);

            assertAppException(() -> customerProfileService.getProfile(staffUserId),
                    CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
            verifyNoInteractions(customerHobbyRepository, hobbyService);
        }
    }

    // ================= getPublicProfileByUserId =================
    @Nested
    class GetPublicProfile {

        // UTCID01
        @Test
        void getPublicProfile_completeProfile_shouldReturnPublicFields() {
            givenCustomerFound();
            givenSelectedHobbies(hobbyCake);

            CustomerPublicProfileResponse response = customerProfileService.getPublicProfileByUserId(user.getUserId());

            assertThat(response.userId()).isEqualTo(user.getUserId());
            assertThat(response.customerId()).isEqualTo(customer.getId());
            assertThat(response.fullName()).isEqualTo("Nguyen Van An");
            assertThat(response.avatarUrl()).isEqualTo("https://cdn.bakerai.vn/avatars/users/a.png");
            assertThat(response.skillLevel()).isEqualTo(SkillLevel.INTERMEDIATE);
            assertThat(response.gender()).isEqualTo("MALE");
            assertThat(response.dateOfBirth()).isEqualTo("2002-05-21");
            assertThat(response.hobbies()).extracting(HobbyResponse::id).containsExactly(hobbyCake);
        }

        // UTCID02
        @Test
        void getPublicProfile_minimalProfile_shouldReturnNullsAndEmptyHobbies() {
            user.setAvatarUrl(null);
            user.setGender(null);
            user.setBod(null);
            customer.setSkillLevel(null);
            givenCustomerFound();
            givenSelectedHobbies();

            CustomerPublicProfileResponse response = customerProfileService.getPublicProfileByUserId(user.getUserId());

            assertThat(response.fullName()).isEqualTo("Nguyen Van An");
            assertThat(response.avatarUrl()).isNull();
            assertThat(response.skillLevel()).isNull();
            assertThat(response.gender()).isNull();
            assertThat(response.dateOfBirth()).isNull();
            assertThat(response.hobbies()).isEmpty();
        }

        // UTCID03
        @Test
        void getPublicProfile_unknownUser_shouldThrowProfileNotFound() {
            UUID unknown = UUID.randomUUID();
            givenNoCustomerProfile(unknown);

            assertAppException(() -> customerProfileService.getPublicProfileByUserId(unknown),
                    CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
        }
    }

    // ================= updateProfile =================
    @Nested
    class UpdateProfile {

        private void givenSaveReturnsArgument() {
            when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        // UTCID01
        @Test
        void updateProfile_newSkillLevel_shouldSaveAndPublishEvent() {
            givenCustomerFound();
            givenSaveReturnsArgument();
            givenSelectedHobbies(hobbyCake);

            CustomerProfileResponse response = customerProfileService.updateProfile(user.getUserId(),
                    new UpdateCustomerProfileRequest(SkillLevel.ADVANCED));

            assertThat(response.skillLevel()).isEqualTo(SkillLevel.ADVANCED);
            assertThat(response.hobbies()).extracting(HobbyResponse::id).containsExactly(hobbyCake);
            verify(customerRepository).save(customer);
            verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customer.getId()));
        }

        // UTCID02
        @Test
        void updateProfile_nullSkillLevel_shouldClearSkillLevel() {
            givenCustomerFound();
            givenSaveReturnsArgument();
            givenSelectedHobbies();

            CustomerProfileResponse response = customerProfileService.updateProfile(user.getUserId(),
                    new UpdateCustomerProfileRequest(null));

            assertThat(response.skillLevel()).isNull();
            assertThat(customer.getSkillLevel()).isNull();
            verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customer.getId()));
        }

        // UTCID03
        @Test
        void updateProfile_sameSkillLevel_shouldStillSaveAndPublishEvent() {
            givenCustomerFound();
            givenSaveReturnsArgument();
            givenSelectedHobbies();

            CustomerProfileResponse response = customerProfileService.updateProfile(user.getUserId(),
                    new UpdateCustomerProfileRequest(SkillLevel.INTERMEDIATE));

            assertThat(response.skillLevel()).isEqualTo(SkillLevel.INTERMEDIATE);
            verify(customerRepository).save(customer);
            verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customer.getId()));
        }

        // UTCID04
        @Test
        void updateProfile_noCustomerProfile_shouldThrowProfileNotFound() {
            UUID unknown = UUID.randomUUID();
            givenNoCustomerProfile(unknown);

            assertAppException(() -> customerProfileService.updateProfile(unknown,
                    new UpdateCustomerProfileRequest(SkillLevel.ADVANCED)), CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
            verify(customerRepository, never()).save(any());
            verifyNoInteractions(eventPublisher);
        }
    }

    // ================= updateHobbies =================
    @Nested
    class UpdateHobbies {

        @SuppressWarnings("unchecked")
        private List<CustomerHobby> savedLinks() {
            ArgumentCaptor<List<CustomerHobby>> captor = ArgumentCaptor.forClass(List.class);
            verify(customerHobbyRepository).saveAll(captor.capture());
            return captor.getValue();
        }

        /** Hobbies the customer has chosen before this request. */
        private void givenCurrentHobbies(UUID... hobbyIds) {
            when(customerHobbyRepository.findAllByCustomerId(customer.getId())).thenReturn(
                    java.util.Arrays.stream(hobbyIds).map(id -> new CustomerHobby(customer.getId(), id)).toList());
        }

        private HobbyResponse inactiveHobby(UUID id, String name) {
            return new HobbyResponse(id, name, name + " lovers", false);
        }

        private void assertNothingChanged() {
            verify(customerHobbyRepository, never()).deleteAllByCustomerId(any());
            verify(customerHobbyRepository, never()).saveAll(anyList());
            verifyNoInteractions(eventPublisher);
        }

        // UTCID01
        @Test
        void updateHobbies_twoActiveHobbies_shouldReplaceSelectionAndPublishEvent() {
            givenCustomerFound();
            Set<UUID> selection = Set.of(hobbyCake, hobbyBread);
            List<HobbyResponse> active = List.of(hobby(hobbyCake, "Cake"), hobby(hobbyBread, "Bread"));
            when(hobbyService.getActiveByIds(selection)).thenReturn(active);
            when(hobbyService.getByIds(selection)).thenReturn(active);

            CustomerProfileResponse response = customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(selection));

            InOrder order = inOrder(customerHobbyRepository, eventPublisher);
            order.verify(customerHobbyRepository).deleteAllByCustomerId(customer.getId());
            order.verify(customerHobbyRepository).saveAll(anyList());
            order.verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customer.getId()));
            assertThat(savedLinks())
                    .allSatisfy(link -> assertThat(link.getCustomerId()).isEqualTo(customer.getId()))
                    .extracting(CustomerHobby::getHobbyId).containsExactlyInAnyOrder(hobbyCake, hobbyBread);
            assertThat(response.hobbies()).isEqualTo(active);
        }

        // UTCID02
        @Test
        void updateHobbies_emptySelection_shouldRemoveAllHobbies() {
            givenCustomerFound();
            when(hobbyService.getActiveByIds(Set.of())).thenReturn(List.of());

            CustomerProfileResponse response = customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(Set.of()));

            verify(customerHobbyRepository).deleteAllByCustomerId(customer.getId());
            assertThat(savedLinks()).isEmpty();
            assertThat(response.hobbies()).isEmpty();
            verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customer.getId()));
        }

        // UTCID03
        @Test
        void updateHobbies_oneHobbyReplacingPreviousSelection_shouldKeepOnlyNewHobby() {
            givenCustomerFound();
            when(hobbyService.getActiveByIds(Set.of(hobbyCookie))).thenReturn(List.of(hobby(hobbyCookie, "Cookie")));
            when(hobbyService.getByIds(Set.of(hobbyCookie))).thenReturn(List.of(hobby(hobbyCookie, "Cookie")));

            CustomerProfileResponse response = customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(Set.of(hobbyCookie)));

            verify(customerHobbyRepository).deleteAllByCustomerId(customer.getId());
            assertThat(savedLinks()).extracting(CustomerHobby::getHobbyId).containsExactly(hobbyCookie);
            assertThat(response.hobbies()).extracting(HobbyResponse::id).containsExactly(hobbyCookie);
        }

        // UTCID04
        @Test
        void updateHobbies_oneInactiveOrUnknownHobby_shouldRejectAndKeepOldSelection() {
            givenCustomerFound();
            Set<UUID> selection = Set.of(hobbyCake, hobbyBread);
            when(hobbyService.getActiveByIds(selection)).thenReturn(List.of(hobby(hobbyCake, "Cake")));

            assertAppException(() -> customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(selection)), CustomerErrorCode.INVALID_HOBBY_SELECTION);
            assertNothingChanged();
        }

        // UTCID05
        @Test
        void updateHobbies_allHobbiesUnknown_shouldRejectAndKeepOldSelection() {
            givenCustomerFound();
            Set<UUID> selection = Set.of(UUID.randomUUID());
            when(hobbyService.getActiveByIds(selection)).thenReturn(List.of());

            assertAppException(() -> customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(selection)), CustomerErrorCode.INVALID_HOBBY_SELECTION);
            assertNothingChanged();
        }

        // UTCID06
        @Test
        void updateHobbies_noCustomerProfile_shouldThrowProfileNotFound() {
            UUID unknown = UUID.randomUUID();
            givenNoCustomerProfile(unknown);

            assertAppException(() -> customerProfileService.updateHobbies(unknown,
                    new UpdateCustomerHobbiesRequest(Set.of(hobbyCake))), CustomerErrorCode.CUSTOMER_PROFILE_NOT_FOUND);
            verifyNoInteractions(hobbyService);
            assertNothingChanged();
        }

        // UTCID07
        @Test
        void updateHobbies_addHobbyWhileKeepingOneThatWasTurnedOff_shouldSaveAll() {
            givenCustomerFound();
            givenCurrentHobbies(hobbyCake, hobbyBread);
            Set<UUID> selection = Set.of(hobbyCake, hobbyBread, hobbyCookie);
            when(hobbyService.getActiveByIds(Set.of(hobbyCookie))).thenReturn(List.of(hobby(hobbyCookie, "Cookie")));
            List<HobbyResponse> selected = List.of(inactiveHobby(hobbyCake, "Cake"), hobby(hobbyBread, "Bread"),
                    hobby(hobbyCookie, "Cookie"));
            when(hobbyService.getByIds(selection)).thenReturn(selected);

            CustomerProfileResponse response = customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(selection));

            assertThat(savedLinks()).extracting(CustomerHobby::getHobbyId)
                    .containsExactlyInAnyOrder(hobbyCake, hobbyBread, hobbyCookie);
            assertThat(response.hobbies()).isEqualTo(selected);
            verify(eventPublisher).publishEvent(new CustomerProfileChangedEvent(customer.getId()));
        }

        // UTCID08
        @Test
        void updateHobbies_removeHobbyThatWasTurnedOff_shouldKeepTheRest() {
            givenCustomerFound();
            givenCurrentHobbies(hobbyCake, hobbyBread);
            when(hobbyService.getActiveByIds(Set.of())).thenReturn(List.of());
            when(hobbyService.getByIds(Set.of(hobbyBread))).thenReturn(List.of(hobby(hobbyBread, "Bread")));

            CustomerProfileResponse response = customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(Set.of(hobbyBread)));

            verify(customerHobbyRepository).deleteAllByCustomerId(customer.getId());
            assertThat(savedLinks()).extracting(CustomerHobby::getHobbyId).containsExactly(hobbyBread);
            assertThat(response.hobbies()).extracting(HobbyResponse::id).containsExactly(hobbyBread);
        }

        // UTCID09
        @Test
        void updateHobbies_addHobbyThatIsTurnedOff_shouldRejectAndKeepOldSelection() {
            givenCustomerFound();
            givenCurrentHobbies(hobbyBread);
            when(hobbyService.getActiveByIds(Set.of(hobbyCake))).thenReturn(List.of());

            assertAppException(() -> customerProfileService.updateHobbies(user.getUserId(),
                    new UpdateCustomerHobbiesRequest(Set.of(hobbyBread, hobbyCake))), CustomerErrorCode.INVALID_HOBBY_SELECTION);
            assertNothingChanged();
        }
    }
}
