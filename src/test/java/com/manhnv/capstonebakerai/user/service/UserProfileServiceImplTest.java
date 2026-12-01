package com.manhnv.capstonebakerai.user.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.user.dto.UpdateUserProfileRequest;
import com.manhnv.capstonebakerai.user.dto.UserProfileResponse;
import com.manhnv.capstonebakerai.user.entity.User;
import com.manhnv.capstonebakerai.user.enums.Role;
import com.manhnv.capstonebakerai.user.enums.UserStatus;
import com.manhnv.capstonebakerai.user.exception.UserErrorCode;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for UserProfileServiceImpl (own profile and avatar).
 * UTCID numbers match sheets "GetUserProfile", "UpdateUserProfile", "UploadAvatar" and "DeleteAvatar" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class UserProfileServiceImplTest {

    private static final String PUBLIC_PREFIX = "https://cdn.bakerai.vn/";
    private static final long MAX_AVATAR_SIZE = 5L * 1024 * 1024;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 10, 8, 0);

    @Mock UserRepository userRepository;
    @Mock R2StorageService r2StorageService;

    @InjectMocks UserProfileServiceImpl userProfileService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder()
                .userId(UUID.randomUUID())
                .fullName("Nguyen Van An")
                .email("an@example.com")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .phone("0901234567")
                .address("Ho Chi Minh City")
                .bod("2002-05-21")
                .gender("MALE")
                .createdAt(CREATED_AT)
                .updatedAt(CREATED_AT)
                .build();
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    // ---------- helpers ----------

    private static void assertAppException(ThrowingCallable call, UserErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    private void givenUserFound() {
        when(userRepository.findById(user.getUserId())).thenReturn(Optional.of(user));
    }

    private void givenUnknownUser(UUID id) {
        when(userRepository.findById(id)).thenReturn(Optional.empty());
    }

    private void givenSaveAndFlushReturnsArgument() {
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void givenPublicUrls() {
        lenient().when(r2StorageService.publicUrl(anyString()))
                .thenAnswer(invocation -> PUBLIC_PREFIX + invocation.getArgument(0));
    }

    private String ownedAvatarUrl(String fileName) {
        return PUBLIC_PREFIX + "avatars/users/" + user.getUserId() + "/" + fileName;
    }

    private String ownedAvatarKey(String fileName) {
        return "avatars/users/" + user.getUserId() + "/" + fileName;
    }

    private static MockMultipartFile image(String contentType, int size) {
        return new MockMultipartFile("file", "avatar", contentType, new byte[size]);
    }

    /** Object key that was uploaded to the public bucket. */
    private String uploadedKey() {
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(r2StorageService).upload(eq(R2BucketType.PUBLIC), key.capture(), any(byte[].class), anyString());
        return key.getValue();
    }

    private static void commitTransaction() {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        synchronizations.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
    }

    private static void rollbackTransaction() {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
    }

    // ================= getProfile =================
    @Nested
    class GetProfile {

        // UTCID01
        @Test
        void getProfile_existingCustomer_shouldReturnAllFields() {
            givenUserFound();

            UserProfileResponse response = userProfileService.getProfile(user.getUserId());

            assertThat(response.id()).isEqualTo(user.getUserId());
            assertThat(response.fullName()).isEqualTo("Nguyen Van An");
            assertThat(response.email()).isEqualTo("an@example.com");
            assertThat(response.role()).isEqualTo(Role.CUSTOMER);
            assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
            assertThat(response.phone()).isEqualTo("0901234567");
            assertThat(response.address()).isEqualTo("Ho Chi Minh City");
            assertThat(response.dateOfBirth()).isEqualTo("2002-05-21");
            assertThat(response.gender()).isEqualTo("MALE");
            assertThat(response.avatarUrl()).isNull();
            assertThat(response.createdAt()).isEqualTo(CREATED_AT);
        }

        // UTCID02
        @Test
        void getProfile_staffWithAvatar_shouldReturnRoleAndAvatar() {
            user.setRole(Role.STAFF);
            user.setAvatarUrl(ownedAvatarUrl("a.png"));
            givenUserFound();

            UserProfileResponse response = userProfileService.getProfile(user.getUserId());

            assertThat(response.role()).isEqualTo(Role.STAFF);
            assertThat(response.avatarUrl()).isEqualTo(ownedAvatarUrl("a.png"));
        }

        // UTCID03
        @Test
        void getProfile_unknownUser_shouldThrowUserNotFound() {
            UUID unknown = UUID.randomUUID();
            givenUnknownUser(unknown);

            assertAppException(() -> userProfileService.getProfile(unknown), UserErrorCode.USER_NOT_FOUND);
        }
    }

    // ================= updateProfile =================
    @Nested
    class UpdateProfile {

        private void givenSaveReturnsArgument() {
            when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        // UTCID01
        @Test
        void updateProfile_allFields_shouldSaveAndKeepAccountFields() {
            givenUserFound();
            givenSaveReturnsArgument();

            UserProfileResponse response = userProfileService.updateProfile(user.getUserId(),
                    new UpdateUserProfileRequest("Nguyen Van Binh", "0912345678", "Da Nang", "2001-01-01", "FEMALE"));

            assertThat(response.fullName()).isEqualTo("Nguyen Van Binh");
            assertThat(response.phone()).isEqualTo("0912345678");
            assertThat(response.address()).isEqualTo("Da Nang");
            assertThat(response.dateOfBirth()).isEqualTo("2001-01-01");
            assertThat(response.gender()).isEqualTo("FEMALE");
            assertThat(response.updatedAt()).isAfter(CREATED_AT);
            assertThat(response.email()).isEqualTo("an@example.com");
            assertThat(response.role()).isEqualTo(Role.CUSTOMER);
            assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
            verify(userRepository).save(user);
        }

        // UTCID02
        @Test
        void updateProfile_nameWithSpaces_shouldTrimName() {
            givenUserFound();
            givenSaveReturnsArgument();

            UserProfileResponse response = userProfileService.updateProfile(user.getUserId(),
                    new UpdateUserProfileRequest("  Nguyen Van Binh  ", null, null, null, null));

            assertThat(response.fullName()).isEqualTo("Nguyen Van Binh");
        }

        // UTCID03
        @Test
        void updateProfile_optionalFieldsNull_shouldClearThem() {
            givenUserFound();
            givenSaveReturnsArgument();

            UserProfileResponse response = userProfileService.updateProfile(user.getUserId(),
                    new UpdateUserProfileRequest("Nguyen Van An", null, null, null, null));

            assertThat(response.phone()).isNull();
            assertThat(response.address()).isNull();
            assertThat(response.dateOfBirth()).isNull();
            assertThat(response.gender()).isNull();
        }

        // UTCID04
        @Test
        void updateProfile_nameWith100Characters_shouldKeepName() {
            givenUserFound();
            givenSaveReturnsArgument();
            String fullName = "N".repeat(100);

            UserProfileResponse response = userProfileService.updateProfile(user.getUserId(),
                    new UpdateUserProfileRequest(fullName, null, null, null, null));

            assertThat(response.fullName()).isEqualTo(fullName);
        }

        // UTCID05
        @Test
        void updateProfile_unknownUser_shouldThrowUserNotFound() {
            UUID unknown = UUID.randomUUID();
            givenUnknownUser(unknown);

            assertAppException(() -> userProfileService.updateProfile(unknown,
                    new UpdateUserProfileRequest("Nguyen Van An", null, null, null, null)), UserErrorCode.USER_NOT_FOUND);
            verify(userRepository, never()).save(any());
        }

        // UTCID06
        @Disabled("DF-PROF-01: UpdateUserProfileRequest.fullName has no @NotBlank, so a request without fullName "
                + "reaches request.fullName().trim() and fails with NullPointerException (HTTP 500). Re-enable after the fix.")
        @Test
        void updateProfile_fullNameNull_shouldRejectAndKeepProfile() {
            givenUserFound();

            assertThatThrownBy(() -> userProfileService.updateProfile(user.getUserId(),
                    new UpdateUserProfileRequest(null, "0912345678", null, null, null)))
                    .isInstanceOf(AppException.class);
            assertThat(user.getFullName()).isEqualTo("Nguyen Van An");
            verify(userRepository, never()).save(any());
        }

        // UTCID07
        @Disabled("DF-PROF-02: a blank fullName (\"   \") is trimmed to \"\" and saved, leaving the account "
                + "without a name. Re-enable after the fix.")
        @Test
        void updateProfile_blankFullName_shouldRejectAndKeepProfile() {
            givenUserFound();

            assertThatThrownBy(() -> userProfileService.updateProfile(user.getUserId(),
                    new UpdateUserProfileRequest("   ", null, null, null, null)))
                    .isInstanceOf(AppException.class);
            assertThat(user.getFullName()).isEqualTo("Nguyen Van An");
            verify(userRepository, never()).save(any());
        }
    }

    // ================= uploadAvatar =================
    @Nested
    class UploadAvatar {

        private UserProfileResponse upload(String contentType, int size) {
            return userProfileService.uploadAvatar(user.getUserId(), image(contentType, size));
        }

        private void givenReadyToUpload() {
            givenUserFound();
            givenPublicUrls();
            givenSaveAndFlushReturnsArgument();
        }

        private void assertRejectedBeforeUpload() {
            verifyNoInteractions(r2StorageService, userRepository);
        }

        // UTCID01
        @Test
        void uploadAvatar_pngWithoutPreviousAvatar_shouldUploadAndSaveUrl() {
            givenReadyToUpload();

            UserProfileResponse response = upload("image/png", 1024);

            String key = uploadedKey();
            assertThat(key).matches("avatars/users/" + user.getUserId() + "/[0-9a-f-]{36}\\.png");
            verify(r2StorageService).upload(R2BucketType.PUBLIC, key, new byte[1024], "image/png");
            assertThat(response.avatarUrl()).isEqualTo(PUBLIC_PREFIX + key);
            assertThat(response.updatedAt()).isAfter(CREATED_AT);
            verify(userRepository).saveAndFlush(user);
            verify(r2StorageService, never()).delete(any(), anyString());
        }

        // UTCID02
        @Test
        void uploadAvatar_jpeg_shouldUseJpgExtension() {
            givenReadyToUpload();

            upload("image/jpeg", 1024);

            assertThat(uploadedKey()).endsWith(".jpg");
        }

        // UTCID03
        @Test
        void uploadAvatar_exactly5Megabytes_shouldBeAccepted() {
            givenReadyToUpload();

            UserProfileResponse response = upload("image/png", (int) MAX_AVATAR_SIZE);

            assertThat(response.avatarUrl()).startsWith(PUBLIC_PREFIX + "avatars/users/");
        }

        // UTCID04
        @Test
        void uploadAvatar_5MegabytesPlusOneByte_shouldThrowAvatarTooLarge() {
            assertAppException(() -> upload("image/png", (int) MAX_AVATAR_SIZE + 1), UserErrorCode.AVATAR_TOO_LARGE);
            assertRejectedBeforeUpload();
        }

        // UTCID05
        @Test
        void uploadAvatar_emptyFile_shouldThrowAvatarRequired() {
            assertAppException(() -> upload("image/png", 0), UserErrorCode.AVATAR_REQUIRED);
            assertRejectedBeforeUpload();
        }

        // UTCID06
        @Test
        void uploadAvatar_gif_shouldThrowInvalidAvatarType() {
            assertAppException(() -> upload("image/gif", 1024), UserErrorCode.INVALID_AVATAR_TYPE);
            assertRejectedBeforeUpload();
        }

        // UTCID07
        @Test
        void uploadAvatar_unknownUser_shouldThrowUserNotFoundWithoutUploading() {
            UUID unknown = UUID.randomUUID();
            givenUnknownUser(unknown);

            assertAppException(() -> userProfileService.uploadAvatar(unknown, image("image/png", 1024)),
                    UserErrorCode.USER_NOT_FOUND);
            verifyNoInteractions(r2StorageService);
        }

        // UTCID08
        @Test
        void uploadAvatar_storageUploadFails_shouldThrowStorageFailedAndKeepOldAvatar() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenUserFound();
            givenPublicUrls();
            doThrow(new RuntimeException("R2 unavailable")).when(r2StorageService)
                    .upload(any(), anyString(), any(byte[].class), anyString());

            assertAppException(() -> upload("image/png", 1024), UserErrorCode.AVATAR_STORAGE_FAILED);
            assertThat(user.getAvatarUrl()).isEqualTo(ownedAvatarUrl("old.png"));
            verify(userRepository, never()).saveAndFlush(any());
            verify(r2StorageService, never()).delete(any(), anyString());
        }

        // UTCID09
        @Test
        void uploadAvatar_insideTransactionCommitted_shouldDeleteOldAvatarOnlyAfterCommit() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenReadyToUpload();
            TransactionSynchronizationManager.initSynchronization();

            upload("image/png", 1024);
            verify(r2StorageService, never()).delete(any(), anyString());

            commitTransaction();
            String newKey = uploadedKey();
            verify(r2StorageService).delete(R2BucketType.PUBLIC, ownedAvatarKey("old.png"));
            verify(r2StorageService, never()).delete(R2BucketType.PUBLIC, newKey);
        }

        // UTCID10
        @Test
        void uploadAvatar_previousAvatarInAnotherUsersFolder_shouldNotDeleteIt() {
            user.setAvatarUrl(PUBLIC_PREFIX + "avatars/users/" + UUID.randomUUID() + "/old.png");
            givenReadyToUpload();

            upload("image/png", 1024);

            verify(r2StorageService, never()).delete(any(), anyString());
        }

        // UTCID11
        @Test
        void uploadAvatar_insideTransactionRolledBack_shouldDeleteNewAvatarAndKeepOld() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenReadyToUpload();
            TransactionSynchronizationManager.initSynchronization();

            upload("image/png", 1024);
            rollbackTransaction();

            String newKey = uploadedKey();
            verify(r2StorageService).delete(R2BucketType.PUBLIC, newKey);
            verify(r2StorageService, never()).delete(R2BucketType.PUBLIC, ownedAvatarKey("old.png"));
        }

        // UTCID12
        @Test
        void uploadAvatar_databaseSaveFails_shouldDeleteNewAvatarAndRethrow() {
            givenUserFound();
            givenPublicUrls();
            RuntimeException failure = new IllegalStateException("database unavailable");
            when(userRepository.saveAndFlush(any(User.class))).thenThrow(failure);

            assertThatThrownBy(() -> upload("image/png", 1024)).isSameAs(failure);
            String newKey = uploadedKey();
            verify(r2StorageService).delete(R2BucketType.PUBLIC, newKey);
        }
    }

    // ================= deleteAvatar =================
    @Nested
    class DeleteAvatar {

        // UTCID01
        @Test
        void deleteAvatar_ownedAvatar_shouldClearUrlAndDeleteObject() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenUserFound();
            givenPublicUrls();
            givenSaveAndFlushReturnsArgument();

            UserProfileResponse response = userProfileService.deleteAvatar(user.getUserId());

            assertThat(response.avatarUrl()).isNull();
            assertThat(response.updatedAt()).isAfter(CREATED_AT);
            verify(userRepository).saveAndFlush(user);
            verify(r2StorageService).delete(R2BucketType.PUBLIC, ownedAvatarKey("old.png"));
        }

        // UTCID02
        @Test
        void deleteAvatar_noAvatar_shouldSaveWithoutDeletingObject() {
            givenUserFound();
            givenSaveAndFlushReturnsArgument();

            UserProfileResponse response = userProfileService.deleteAvatar(user.getUserId());

            assertThat(response.avatarUrl()).isNull();
            verifyNoInteractions(r2StorageService);
        }

        // UTCID03
        @Test
        void deleteAvatar_externalAvatar_shouldClearUrlButKeepExternalFile() {
            user.setAvatarUrl("https://lh3.googleusercontent.com/a/photo.png");
            givenUserFound();
            givenPublicUrls();
            givenSaveAndFlushReturnsArgument();

            UserProfileResponse response = userProfileService.deleteAvatar(user.getUserId());

            assertThat(response.avatarUrl()).isNull();
            verify(r2StorageService, never()).delete(any(), anyString());
        }

        // UTCID04
        @Test
        void deleteAvatar_insideTransactionCommitted_shouldDeleteObjectOnlyAfterCommit() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenUserFound();
            givenPublicUrls();
            givenSaveAndFlushReturnsArgument();
            TransactionSynchronizationManager.initSynchronization();

            userProfileService.deleteAvatar(user.getUserId());
            verify(r2StorageService, never()).delete(any(), anyString());

            commitTransaction();
            verify(r2StorageService).delete(R2BucketType.PUBLIC, ownedAvatarKey("old.png"));
        }

        // UTCID05
        @Test
        void deleteAvatar_insideTransactionRolledBack_shouldKeepObject() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenUserFound();
            givenPublicUrls();
            givenSaveAndFlushReturnsArgument();
            TransactionSynchronizationManager.initSynchronization();

            userProfileService.deleteAvatar(user.getUserId());
            rollbackTransaction();

            verify(r2StorageService, never()).delete(any(), anyString());
        }

        // UTCID06
        @Test
        void deleteAvatar_unknownUser_shouldThrowUserNotFound() {
            UUID unknown = UUID.randomUUID();
            givenUnknownUser(unknown);

            assertAppException(() -> userProfileService.deleteAvatar(unknown), UserErrorCode.USER_NOT_FOUND);
            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(r2StorageService);
        }

        // UTCID07
        @Test
        void deleteAvatar_storageDeleteFails_shouldStillSucceed() {
            user.setAvatarUrl(ownedAvatarUrl("old.png"));
            givenUserFound();
            givenPublicUrls();
            givenSaveAndFlushReturnsArgument();
            doThrow(new RuntimeException("R2 delete failed")).when(r2StorageService).delete(any(), anyString());

            UserProfileResponse response = userProfileService.deleteAvatar(user.getUserId());

            assertThat(response.avatarUrl()).isNull();
        }
    }
}
