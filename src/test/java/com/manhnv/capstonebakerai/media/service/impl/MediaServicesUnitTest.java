package com.manhnv.capstonebakerai.media.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.config.R2Properties;
import com.manhnv.capstonebakerai.media.dto.request.CreateVideoUploadRequest;
import com.manhnv.capstonebakerai.media.dto.response.MediaResponse;
import com.manhnv.capstonebakerai.media.dto.response.VideoUploadUrlResponse;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.exception.MediaErrorCode;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.scheduler.MediaCleanupScheduler;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.media.service.R2StorageService.PresignedUpload;
import com.manhnv.capstonebakerai.media.service.R2StorageService.StoredObject;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.http.ContentStreamProvider;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MediaServicesUnitTest {

    private static final int MB = 1024 * 1024;
    private final R2StorageService storage = mock(R2StorageService.class);
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final MediaCleanupService cleanupService = mock(MediaCleanupService.class);
    private final MediaServiceImpl mediaService = new MediaServiceImpl(storage, mediaRepository, cleanupService);
    private final UUID uploaderId = UUID.randomUUID();

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    @BeforeEach
    void setUp() {
        TestAuth.login(uploaderId, "ROLE_CUSTOMER");
        when(storage.publicUrl(anyString())).thenAnswer(inv -> "https://cdn.example.com/" + inv.getArgument(0));
        when(mediaRepository.save(any())).thenAnswer(inv -> {
            Media media = inv.getArgument(0);
            media.setId(UUID.randomUUID());
            return media;
        });
    }

    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        return bytes;
    }

    private static void assertError(ThrowableAssert.ThrowingCallable call, MediaErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(code);
    }

    private static byte[] png(int size) {
        byte[] bytes = new byte[size];
        int[] signature = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        for (int i = 0; i < signature.length; i++) bytes[i] = (byte) signature[i];
        return bytes;
    }

    private static byte[] ascii(int size, int offset, String text, byte[] base) {
        byte[] bytes = base == null ? new byte[size] : base;
        byte[] t = text.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(t, 0, bytes, offset, t.length);
        return bytes;
    }

    private static byte[] webp(int size) {
        return ascii(size, 8, "WEBP", ascii(size, 0, "RIFF", null));
    }

    private static byte[] ftyp(int size) {
        return ascii(size, 4, "ftyp", null);
    }

    private static byte[] webm(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = 0x1A;
        bytes[1] = 0x45;
        bytes[2] = (byte) 0xDF;
        bytes[3] = (byte) 0xA3;
        return bytes;
    }

    private static MultipartFile file(String name, String type, byte[] content) {
        return new MockMultipartFile("files", name, type, content);
    }

    private static MultipartFile sizedOnly(long size) {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(size);
        when(file.getOriginalFilename()).thenReturn("big.bin");
        return file;
    }

    private List<String> uploadedKeys() {
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(storage, org.mockito.Mockito.atLeastOnce()).upload(eq(R2BucketType.PUBLIC), keys.capture(), any(ContentStreamProvider.class), anyLong(), anyString());
        return keys.getAllValues();
    }

    // UTCID01
    @Test
    void uploadImages_oneJpeg_shouldStoreTempImageWithPublicUrl() {
        List<MediaResponse> result = mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(MB))));
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getStatus()).isEqualTo(MediaStatus.TEMP);
        assertThat(result.get(0).getType()).isEqualTo(MediaType.IMAGE);
        assertThat(result.get(0).getUrl()).matches("https://cdn\\.example\\.com/media/images/[0-9a-f-]+\\.jpg");
    }

    // UTCID02
    @Test
    void uploadImages_pngAndWebp_shouldKeepEachExtension() {
        List<MediaResponse> result = mediaService.uploadImages(List.of(file("a.png", "image/png", png(1000)), file("b.webp", "image/webp", webp(1000))));
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getUrl()).endsWith(".png");
        assertThat(result.get(1).getUrl()).endsWith(".webp");
    }

    // UTCID03
    @Test
    void uploadImages_jpegNamedPng_shouldUseRealTypeFromContent() {
        List<MediaResponse> result = mediaService.uploadImages(List.of(file("photo.png", "image/png", jpeg(1000))));
        assertThat(result.get(0).getUrl()).endsWith(".jpg");
        verify(storage).upload(eq(R2BucketType.PUBLIC), anyString(), any(ContentStreamProvider.class), anyLong(), eq("image/jpeg"));
    }

    // UTCID04
    @Test
    void uploadImages_tenFilesOf2Megabytes_shouldUploadAll() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 10; i++) files.add(file("p" + i + ".jpg", "image/jpeg", jpeg(2 * MB)));
        assertThat(mediaService.uploadImages(files)).hasSize(10).allSatisfy(m -> assertThat(m.getStatus()).isEqualTo(MediaStatus.TEMP));
    }

    // UTCID05
    @Test
    void uploadImages_fileOfExactly5Megabytes_shouldBeAccepted() {
        assertThat(mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(5 * MB))))).hasSize(1);
    }

    // UTCID06
    @Test
    void uploadImages_nullOrEmptyList_shouldThrowFileRequired() {
        assertError(() -> mediaService.uploadImages(null), MediaErrorCode.FILE_REQUIRED);
        assertError(() -> mediaService.uploadImages(List.of()), MediaErrorCode.FILE_REQUIRED);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void uploadImages_elevenFiles_shouldThrowTooManyFiles() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 11; i++) files.add(file("p" + i + ".jpg", "image/jpeg", jpeg(100)));
        assertError(() -> mediaService.uploadImages(files), MediaErrorCode.TOO_MANY_FILES);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID08
    @Test
    void uploadImages_oneEmptyFile_shouldThrowFileRequired() {
        assertError(() -> mediaService.uploadImages(List.of(
                        file("a.jpg", "image/jpeg", jpeg(100)), file("b.jpg", "image/jpeg", new byte[0]))),
                MediaErrorCode.FILE_REQUIRED);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID09
    @Test
    void uploadImages_fileOver5Megabytes_shouldThrowFileTooLarge() {
        assertError(() -> mediaService.uploadImages(List.of(sizedOnly(5L * MB + 1))),
                MediaErrorCode.FILE_TOO_LARGE);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID10
    @Test
    void uploadImages_totalSizeOverLimit_shouldThrowTotalSizeExceeded() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 6; i++) files.add(sizedOnly(4L * MB + MB / 2));
        assertError(() -> mediaService.uploadImages(files), MediaErrorCode.TOTAL_SIZE_EXCEEDED);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID11
    @Test
    void uploadImages_gif_shouldThrowInvalidImageType() {
        byte[] gif = ascii(100, 0, "GIF89a", null);
        assertError(() -> mediaService.uploadImages(List.of(file("a.gif", "image/gif", gif))),
                MediaErrorCode.INVALID_IMAGE_TYPE);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID12
    @Test
    void uploadImages_textFileNamedJpg_shouldThrowInvalidImageType() {
        assertError(() -> mediaService.uploadImages(List.of(
                        file("note.jpg", "image/jpeg", "hello world text".getBytes()))),
                MediaErrorCode.INVALID_IMAGE_TYPE);
        verify(mediaRepository, never()).save(any());
    }

    // UTCID13
    @Test
    void uploadImages_storageFailsMidway_shouldDeleteAlreadyUploadedFiles() {
        RuntimeException r2Down = new RuntimeException("R2 unavailable");
        org.mockito.Mockito.doNothing().doThrow(r2Down).when(storage).upload(eq(R2BucketType.PUBLIC), anyString(), any(ContentStreamProvider.class), anyLong(), anyString());
        assertThatThrownBy(() -> mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(100)), file("b.jpg", "image/jpeg", jpeg(100)))))
                .isSameAs(r2Down);
        List<String> keys = uploadedKeys();
        verify(storage).delete(R2BucketType.PUBLIC, keys.get(0));
    }

    private String pendingKey(String uploadId) {
        return "uploads/videos/" + uploaderId + "/" + uploadId;
    }

    private String uploaded(String extension, long size, byte[] header) {
        String uploadId = UUID.randomUUID() + "." + extension;
        when(storage.find(R2BucketType.PRIVATE, pendingKey(uploadId))).thenReturn(Optional.of(new StoredObject(size, "etag")));
        when(storage.readFirstBytes(R2BucketType.PRIVATE, pendingKey(uploadId), "etag", 12)).thenReturn(header);
        return uploadId;
    }

    private VideoUploadUrlResponse presign(String fileName, String contentType, long size) {
        when(storage.createUploadUrl(any(), anyString(), anyString(), anyLong())).thenAnswer(inv ->
                new PresignedUpload(URI.create("https://r2/" + inv.getArgument(1)).toURL(), Instant.EPOCH));
        return mediaService.createVideoUpload(new CreateVideoUploadRequest(fileName, contentType, size));
    }

    @Test
    void createVideoUpload_mp4_shouldSignPrivateKeyOfTheUser() {
        VideoUploadUrlResponse response = presign("clip.mp4", "video/mp4", 1000);
        assertThat(response.uploadId()).matches("[0-9a-f-]{36}\\.mp4");
        assertThat(response.uploadUrl()).isEqualTo("https://r2/" + pendingKey(response.uploadId()));
        assertThat(response.contentType()).isEqualTo("video/mp4");
        assertThat(response.expiresAt()).isEqualTo(Instant.EPOCH);
        verify(storage).createUploadUrl(R2BucketType.PRIVATE, pendingKey(response.uploadId()), "video/mp4", 1000);
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void createVideoUpload_eachSupportedType_shouldChooseContentType() {
        assertThat(presign("clip.mov", "video/quicktime", 1).contentType()).isEqualTo("video/quicktime");
        assertThat(presign("clip.MOV", "application/octet-stream", 1).contentType()).isEqualTo("video/quicktime");
        assertThat(presign("clip.mov", "video/mp4", 1).contentType()).isEqualTo("video/quicktime");
        assertThat(presign("clip.m4v", null, 1).contentType()).isEqualTo("video/mp4");
        assertThat(presign("clip", "video/webm;codecs=vp9", 1).contentType()).isEqualTo("video/webm");
    }

    @Test
    void createVideoUpload_unsupportedType_shouldThrowInvalidVideoType() {
        assertError(() -> presign("clip.avi", "video/x-msvideo", 1), MediaErrorCode.INVALID_VIDEO_TYPE);
        assertError(() -> presign("clip.avi", "", 1), MediaErrorCode.INVALID_VIDEO_TYPE);
        assertError(() -> presign("clip.mp4", "text/html", 1), MediaErrorCode.INVALID_VIDEO_TYPE);
    }

    @Test
    void createVideoUpload_size_shouldAcceptUpTo100Megabytes() {
        assertThat(presign("clip.mp4", "video/mp4", 100L * MB).uploadId()).endsWith(".mp4");
        assertError(() -> presign("clip.mp4", "video/mp4", 100L * MB + 1), MediaErrorCode.FILE_TOO_LARGE);
        assertError(() -> presign("clip.mp4", "video/mp4", 0), MediaErrorCode.FILE_REQUIRED);
    }

    @Test
    void completeVideoUpload_mp4_shouldCopyToPublicBucketAndStoreTempVideo() {
        String uploadId = uploaded("mp4", 100L * MB, ftyp(12));
        MediaResponse response = mediaService.completeVideoUpload(uploadId);
        assertThat(response.getType()).isEqualTo(MediaType.VIDEO);
        assertThat(response.getStatus()).isEqualTo(MediaStatus.TEMP);
        assertThat(response.getUrl()).matches("https://cdn\\.example\\.com/media/videos/[0-9a-f-]+\\.mp4");
        String key = response.getUrl().substring("https://cdn.example.com/".length());
        verify(storage).copy(R2BucketType.PRIVATE, pendingKey(uploadId), "etag", R2BucketType.PUBLIC, key, "video/mp4");
        ArgumentCaptor<Media> saved = ArgumentCaptor.forClass(Media.class);
        verify(mediaRepository).save(saved.capture());
        assertThat(saved.getValue().getUploadedBy()).isEqualTo(uploaderId);
        assertThat(saved.getValue().getTempSince()).isNotNull();
    }

    @Test
    void completeVideoUpload_movAndWebm_shouldUseTypeFromContent() {
        assertThat(mediaService.completeVideoUpload(uploaded("mov", 1000, ftyp(12))).getUrl()).endsWith(".mov");
        assertThat(mediaService.completeVideoUpload(uploaded("mp4", 1000, webm(12))).getUrl()).endsWith(".webm");
    }

    @Test
    void completeVideoUpload_notAVideo_shouldNotPublishFile() {
        String uploadId = uploaded("mp4", 1000, ascii(12, 8, "AVI ", ascii(12, 0, "RIFF", null)));
        assertError(() -> mediaService.completeVideoUpload(uploadId), MediaErrorCode.INVALID_VIDEO_TYPE);
        verify(storage, never()).copy(any(), any(), any(), any(), any(), any());
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void completeVideoUpload_wrongSize_shouldNotPublishFile() {
        String big = uploaded("mp4", 100L * MB + 1, ftyp(12));
        String empty = uploaded("mp4", 0, new byte[0]);
        assertError(() -> mediaService.completeVideoUpload(big), MediaErrorCode.FILE_TOO_LARGE);
        assertError(() -> mediaService.completeVideoUpload(empty), MediaErrorCode.FILE_REQUIRED);
        verify(storage, never()).copy(any(), any(), any(), any(), any(), any());
    }

    @Test
    void completeVideoUpload_missingMalformedOrOtherUsersUpload_shouldThrowNotFound() {
        when(storage.find(any(), anyString())).thenReturn(Optional.empty());
        assertError(() -> mediaService.completeVideoUpload(UUID.randomUUID() + ".mp4"), MediaErrorCode.VIDEO_UPLOAD_NOT_FOUND);
        assertError(() -> mediaService.completeVideoUpload("../" + UUID.randomUUID() + ".mp4"), MediaErrorCode.VIDEO_UPLOAD_NOT_FOUND);
        String uploadId = uploaded("mp4", 1000, ftyp(12));
        TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER");
        assertError(() -> mediaService.completeVideoUpload(uploadId), MediaErrorCode.VIDEO_UPLOAD_NOT_FOUND);
    }

    @Test
    void completeVideoUpload_databaseFails_shouldDeletePublicCopyOnly() {
        String uploadId = uploaded("mp4", 1000, ftyp(12));
        RuntimeException databaseDown = new RuntimeException("database unavailable");
        doThrow(databaseDown).when(mediaRepository).save(any());
        assertThatThrownBy(() -> mediaService.completeVideoUpload(uploadId)).isSameAs(databaseDown);
        verify(storage).delete(eq(R2BucketType.PUBLIC), org.mockito.ArgumentMatchers.startsWith("media/videos/"));
        verify(storage, never()).delete(eq(R2BucketType.PRIVATE), anyString());
    }

    private Media stored(MediaStatus status) {
        Media media = Media.builder().id(UUID.randomUUID()).type(MediaType.IMAGE).status(status).url("https://cdn.example.com/media/images/a.jpg").uploadedBy(uploaderId).build();
        when(mediaRepository.findById(media.getId())).thenReturn(Optional.of(media));
        return media;
    }

    // UTCID01
    @Test
    void deleteMedia_tempMediaOfUploader_shouldMarkDeletingAndCleanUp() {
        Media media = stored(MediaStatus.TEMP);
        assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(mediaRepository).saveAndFlush(media);
        verify(cleanupService).deleteIfTempOrDeleting(media.getId());
    }

    // UTCID02
    @Test
    void deleteMedia_alreadyDeleting_shouldRetryCleanup() {
        Media media = stored(MediaStatus.DELETING);
        assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(cleanupService).deleteIfTempOrDeleting(media.getId());
    }

    // UTCID03
    @Test
    void deleteMedia_cleanupFails_shouldStayDeletingForScheduler() {
        Media media = stored(MediaStatus.TEMP);
        when(cleanupService.deleteIfTempOrDeleting(media.getId())).thenThrow(new RuntimeException("R2 down"));
        assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
        assertThat(media.getStatus()).isEqualTo(MediaStatus.DELETING);
    }

    // UTCID04
    @Test
    void deleteMedia_unknownId_shouldThrowMediaNotFound() {
        assertError(() -> mediaService.deleteMedia(UUID.randomUUID()), MediaErrorCode.MEDIA_NOT_FOUND);
    }

    // UTCID05
    @Test
    void deleteMedia_attachedMedia_shouldThrowMediaInUse() {
        Media media = stored(MediaStatus.ATTACHED);
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(MediaErrorCode.MEDIA_IN_USE);
        verify(mediaRepository, never()).saveAndFlush(any());
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    // UTCID06
    @Test
    void deleteMedia_mediaOfAnotherCustomer_shouldThrowAccessDenied() {
        Media media = stored(MediaStatus.TEMP);
        TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER");
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(media.getStatus()).isEqualTo(MediaStatus.TEMP);
        verify(mediaRepository, never()).saveAndFlush(any());
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    // UTCID07
    @Test
    void deleteMedia_mediaWithoutUploader_shouldThrowAccessDenied() {
        Media media = stored(MediaStatus.TEMP);
        media.setUploadedBy(null);
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    // UTCID08
    @Test
    void deleteMedia_adminOrManager_shouldDeleteAnyTempMedia() {
        for (String role : List.of("ROLE_ADMIN", "ROLE_MANAGER")) {
            Media media = stored(MediaStatus.TEMP);
            TestAuth.login(UUID.randomUUID(), role);
            assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
            verify(cleanupService).deleteIfTempOrDeleting(media.getId());
        }
    }

    // UTCID09
    @Test
    void deleteMedia_attachedMediaAsAdmin_shouldThrowMediaInUse() {
        Media media = stored(MediaStatus.ATTACHED);
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(MediaErrorCode.MEDIA_IN_USE);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    // UTCID10
    @Test
    void deleteMedia_mediaOfAnotherBakerStaff_shouldThrowAccessDenied() {
        Media media = stored(MediaStatus.TEMP);
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void deleteMedia_tempMediaUsedByProduct_shouldThrowMediaInUse() {
        Media media = stored(MediaStatus.TEMP);
        when(mediaRepository.isReferencedByProduct(media.getUrl())).thenReturn(true);

        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(MediaErrorCode.MEDIA_IN_USE);
        verify(mediaRepository, never()).saveAndFlush(any());
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void uploadImages_signedInUser_shouldRecordUploader() {
        ArgumentCaptor<Media> saved = ArgumentCaptor.forClass(Media.class);
        mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(1000))));
        verify(mediaRepository).save(saved.capture());
        assertThat(saved.getValue().getUploadedBy()).isEqualTo(uploaderId);
    }

    private MediaCleanupServiceImpl cleanup(String publicUrl) {
        return new MediaCleanupServiceImpl(mediaRepository, storage,
                new R2Properties(URI.create("https://r2"), "k", "s", "pub", "priv", publicUrl, Duration.ofMinutes(5)));
    }

    private Media storedWithUrl(MediaStatus status, String url) {
        Media media = Media.builder().id(UUID.randomUUID()).type(MediaType.IMAGE).status(status).url(url).build();
        when(mediaRepository.findByIdForUpdate(media.getId())).thenReturn(Optional.of(media));
        return media;
    }

    // UTCID01
    @Test
    void deleteMediaIfTempOrDeleting_tempMedia_shouldDeleteFileAndRow() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isTrue();
        verify(storage).delete(R2BucketType.PUBLIC, "media/images/a.jpg");
        verify(mediaRepository).delete(media);
    }

    // UTCID02
    @Test
    void deleteMediaIfTempOrDeleting_deletingMedia_shouldDeleteRow() {
        Media media = storedWithUrl(MediaStatus.DELETING, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isTrue();
        verify(mediaRepository).delete(media);
    }

    // UTCID03
    @Test
    void deleteMediaIfTempOrDeleting_publicUrlWithTrailingSlash_shouldResolveKey() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com/").deleteIfTempOrDeleting(media.getId())).isTrue();
        verify(storage).delete(R2BucketType.PUBLIC, "media/images/a.jpg");
    }

    // UTCID04
    @Test
    void deleteMediaIfTempOrDeleting_unknownId_shouldReturnFalse() {
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(UUID.randomUUID())).isFalse();
        verify(storage, never()).delete(any(), any());
    }

    // UTCID05
    @Test
    void deleteMediaIfTempOrDeleting_attachedMedia_shouldReturnFalseAndKeepIt() {
        Media media = storedWithUrl(MediaStatus.ATTACHED, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isFalse();
        verify(storage, never()).delete(any(), any());
        verify(mediaRepository, never()).delete(any());
    }

    // UTCID06
    @Test
    void deleteMediaIfTempOrDeleting_urlOutsidePublicBucket_shouldThrowAndKeepRow() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://other.com/a.jpg");
        assertThatThrownBy(() -> cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId()))
                .isInstanceOf(IllegalStateException.class).hasMessage("URL không thuộc R2 public URL: https://other.com/a.jpg");
        verify(mediaRepository, never()).delete(any());
    }

    private final MediaCleanupScheduler scheduler = new MediaCleanupScheduler(mediaRepository, cleanupService);

    @Test
    void deleteMediaIfTempOrDeleting_tempImageUsedByProduct_shouldKeepAndMarkAttached() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://cdn.example.com/media/images/old.jpg");
        media.setTempSince(Instant.now().minus(Duration.ofHours(48)));
        when(mediaRepository.isReferencedByProduct(media.getUrl())).thenReturn(true);

        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isFalse();
        assertThat(media.getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(media.getTempSince()).isNull();
        verify(storage, never()).delete(any(), any());
        verify(mediaRepository, never()).delete(any());
    }

    private static List<UUID> ids(int count) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) ids.add(UUID.randomUUID());
        return ids;
    }

    // UTCID01
    @Test
    void runMediaCleanup_oneBatch_shouldCleanEveryMedia() {
        List<UUID> batch = ids(3);
        when(mediaRepository.findCleanupIds(eq(MediaStatus.TEMP), eq(MediaStatus.DELETING), any(), any())).thenReturn(batch, List.of());
        when(cleanupService.deleteIfTempOrDeleting(any())).thenReturn(true);
        scheduler.run();
        verify(cleanupService, times(3)).deleteIfTempOrDeleting(any());
    }

    // UTCID02
    @Test
    void runMediaCleanup_severalBatches_shouldLoopUntilNoneLeft() {
        when(mediaRepository.findCleanupIds(eq(MediaStatus.TEMP), eq(MediaStatus.DELETING), any(), any())).thenReturn(ids(100), ids(50), List.of());
        when(cleanupService.deleteIfTempOrDeleting(any())).thenReturn(true);
        scheduler.run();
        verify(cleanupService, times(150)).deleteIfTempOrDeleting(any());
        verify(mediaRepository, times(3)).findCleanupIds(any(), any(), any(), any());
    }

    // UTCID03
    @Test
    void runMediaCleanup_nothingToClean_shouldDoNothing() {
        when(mediaRepository.findCleanupIds(any(), any(), any(), any())).thenReturn(List.of());
        scheduler.run();
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    // UTCID04
    @Test
    void runMediaCleanup_everyCleanupFails_shouldStopAfterTheBatch() {
        when(mediaRepository.findCleanupIds(any(), any(), any(), any())).thenReturn(ids(2));
        when(cleanupService.deleteIfTempOrDeleting(any())).thenThrow(new RuntimeException("R2 down"));
        scheduler.run();
        verify(mediaRepository, times(1)).findCleanupIds(any(), any(), any(), any());
        verify(cleanupService, times(2)).deleteIfTempOrDeleting(any());
    }

    // UTCID05
    @Test
    void runMediaCleanup_oneCleanupFails_shouldContinueWithOthers() {
        List<UUID> batch = ids(3);
        UUID failing = batch.get(1);
        when(mediaRepository.findCleanupIds(any(), any(), any(), any())).thenReturn(batch, Collections.singletonList(failing));
        when(cleanupService.deleteIfTempOrDeleting(any())).thenReturn(true);
        doThrow(new RuntimeException("R2 down")).when(cleanupService).deleteIfTempOrDeleting(failing);
        scheduler.run();
        verify(cleanupService).deleteIfTempOrDeleting(batch.get(0));
        verify(cleanupService).deleteIfTempOrDeleting(batch.get(2));
        verify(cleanupService, times(2)).deleteIfTempOrDeleting(failing);
        verify(mediaRepository, times(2)).findCleanupIds(any(), any(), any(), any());
    }

    @Test
    void runMediaCleanup_batchOfPreservedImages_shouldContinueToNextBatch() {
        UUID referenced = UUID.randomUUID();
        UUID unused = UUID.randomUUID();
        when(mediaRepository.findCleanupIds(any(), any(), any(), any()))
                .thenReturn(List.of(referenced), List.of(unused), List.of());
        when(cleanupService.deleteIfTempOrDeleting(referenced)).thenReturn(false);
        when(cleanupService.deleteIfTempOrDeleting(unused)).thenReturn(true);

        scheduler.run();

        verify(cleanupService).deleteIfTempOrDeleting(referenced);
        verify(cleanupService).deleteIfTempOrDeleting(unused);
    }
}
