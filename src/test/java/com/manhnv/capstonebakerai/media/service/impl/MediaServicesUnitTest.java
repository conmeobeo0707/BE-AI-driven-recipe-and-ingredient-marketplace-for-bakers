package com.manhnv.capstonebakerai.media.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.config.R2Properties;
import com.manhnv.capstonebakerai.media.dto.response.MediaResponse;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.scheduler.MediaCleanupScheduler;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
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

    @Test
    void UploadImages_UTCID01() {
        List<MediaResponse> result = mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(MB))));
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getStatus()).isEqualTo(MediaStatus.TEMP);
        assertThat(result.get(0).getType()).isEqualTo(MediaType.IMAGE);
        assertThat(result.get(0).getUrl()).matches("https://cdn\\.example\\.com/media/images/[0-9a-f-]+\\.jpg");
    }

    @Test
    void UploadImages_UTCID02() {
        List<MediaResponse> result = mediaService.uploadImages(List.of(file("a.png", "image/png", png(1000)), file("b.webp", "image/webp", webp(1000))));
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getUrl()).endsWith(".png");
        assertThat(result.get(1).getUrl()).endsWith(".webp");
    }

    @Test
    void UploadImages_UTCID03() {
        List<MediaResponse> result = mediaService.uploadImages(List.of(file("photo.png", "image/png", jpeg(1000))));
        assertThat(result.get(0).getUrl()).endsWith(".jpg");
        verify(storage).upload(eq(R2BucketType.PUBLIC), anyString(), any(ContentStreamProvider.class), anyLong(), eq("image/jpeg"));
    }

    @Test
    void UploadImages_UTCID04() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 10; i++) files.add(file("p" + i + ".jpg", "image/jpeg", jpeg(2 * MB)));
        assertThat(mediaService.uploadImages(files)).hasSize(10).allSatisfy(m -> assertThat(m.getStatus()).isEqualTo(MediaStatus.TEMP));
    }

    @Test
    void UploadImages_UTCID05() {
        assertThat(mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(5 * MB))))).hasSize(1);
    }

    @Test
    void UploadImages_UTCID06() {
        assertThatThrownBy(() -> mediaService.uploadImages(null)).isInstanceOf(AppException.class)
                .hasMessage("Files are required and cannot be empty");
        assertThatThrownBy(() -> mediaService.uploadImages(List.of())).isInstanceOf(AppException.class)
                .hasMessage("Files are required and cannot be empty");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID07() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 11; i++) files.add(file("p" + i + ".jpg", "image/jpeg", jpeg(100)));
        assertThatThrownBy(() -> mediaService.uploadImages(files)).isInstanceOf(AppException.class)
                .hasMessage("Too many files. Maximum allowed: 10");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID08() {
        assertThatThrownBy(() -> mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(100)), file("b.jpg", "image/jpeg", new byte[0]))))
                .isInstanceOf(AppException.class).hasMessage("One or more files are required and cannot be empty");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID09() {
        assertThatThrownBy(() -> mediaService.uploadImages(List.of(sizedOnly(5L * MB + 1))))
                .isInstanceOf(AppException.class).hasMessageStartingWith("File exceeds the maximum allowed size of 5242880 bytes");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID10() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 6; i++) files.add(sizedOnly(4L * MB + MB / 2));
        assertThatThrownBy(() -> mediaService.uploadImages(files)).isInstanceOf(AppException.class)
                .hasMessage("Total file size exceeds the maximum allowed size of 26214400 bytes");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID11() {
        byte[] gif = ascii(100, 0, "GIF89a", null);
        assertThatThrownBy(() -> mediaService.uploadImages(List.of(file("a.gif", "image/gif", gif))))
                .isInstanceOf(AppException.class).hasMessage("Only valid JPEG, PNG, and WebP images are supported");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID12() {
        assertThatThrownBy(() -> mediaService.uploadImages(List.of(file("note.jpg", "image/jpeg", "hello world text".getBytes()))))
                .isInstanceOf(AppException.class).hasMessage("Only valid JPEG, PNG, and WebP images are supported");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadImages_UTCID13() {
        RuntimeException r2Down = new RuntimeException("R2 unavailable");
        org.mockito.Mockito.doNothing().doThrow(r2Down).when(storage).upload(eq(R2BucketType.PUBLIC), anyString(), any(ContentStreamProvider.class), anyLong(), anyString());
        assertThatThrownBy(() -> mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(100)), file("b.jpg", "image/jpeg", jpeg(100)))))
                .isSameAs(r2Down);
        List<String> keys = uploadedKeys();
        verify(storage).delete(R2BucketType.PUBLIC, keys.get(0));
    }

    @Test
    void UploadVideo_UTCID01() {
        MediaResponse response = mediaService.uploadVideo(file("clip.mp4", "video/mp4", ftyp(1000)));
        assertThat(response.getType()).isEqualTo(MediaType.VIDEO);
        assertThat(response.getStatus()).isEqualTo(MediaStatus.TEMP);
        assertThat(response.getUrl()).matches("https://cdn\\.example\\.com/media/videos/[0-9a-f-]+\\.mp4");
    }

    @Test
    void UploadVideo_StreamsWholeFileWithItsSize() throws Exception {
        byte[] content = ftyp(1000);
        content[999] = 42;
        mediaService.uploadVideo(file("clip.mp4", "video/mp4", content));

        ArgumentCaptor<ContentStreamProvider> provider = ArgumentCaptor.forClass(ContentStreamProvider.class);
        verify(storage).upload(eq(R2BucketType.PUBLIC), anyString(), provider.capture(), eq(1000L), eq("video/mp4"));
        // Every call gives a fresh stream from the start, as the SDK needs on a retry.
        try (java.io.InputStream first = provider.getValue().newStream()) {
            assertThat(first.readNBytes(10)).hasSize(10);
        }
        try (java.io.InputStream retry = provider.getValue().newStream()) {
            assertThat(retry.readAllBytes()).isEqualTo(content);
        }
    }

    @Test
    void UploadVideo_UTCID02() {
        assertThat(mediaService.uploadVideo(file("clip.mov", "video/quicktime", ftyp(1000))).getUrl()).endsWith(".mov");
        verify(storage).upload(eq(R2BucketType.PUBLIC), anyString(), any(ContentStreamProvider.class), anyLong(), eq("video/quicktime"));
    }

    @Test
    void UploadVideo_UTCID03() {
        assertThat(mediaService.uploadVideo(file("clip.webm", "video/webm", webm(1000))).getUrl()).endsWith(".webm");
    }

    @Test
    void UploadVideo_UTCID04() {
        assertThat(mediaService.uploadVideo(file("clip.mov", "application/octet-stream", ftyp(1000))).getUrl()).endsWith(".mov");
        verify(storage).upload(eq(R2BucketType.PUBLIC), anyString(), any(ContentStreamProvider.class), anyLong(), eq("video/quicktime"));
    }

    @Test
    void UploadVideo_UTCID05() {
        assertThat(mediaService.uploadVideo(file("big.mp4", "video/mp4", ftyp(50 * MB))).getUrl()).endsWith(".mp4");
    }

    @Test
    void UploadVideo_UTCID06() {
        assertThatThrownBy(() -> mediaService.uploadVideo(null)).isInstanceOf(AppException.class)
                .hasMessage("One or more files are required and cannot be empty");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadVideo_UTCID07() {
        assertThatThrownBy(() -> mediaService.uploadVideo(file("empty.mp4", "video/mp4", new byte[0]))).isInstanceOf(AppException.class)
                .hasMessage("One or more files are required and cannot be empty");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadVideo_UTCID08() {
        assertThatThrownBy(() -> mediaService.uploadVideo(sizedOnly(100L * MB + 1))).isInstanceOf(AppException.class)
                .hasMessageStartingWith("File exceeds the maximum allowed size of 104857600 bytes");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadVideo_UTCID09() {
        assertThatThrownBy(() -> mediaService.uploadVideo(file("clip.avi", "video/x-msvideo", ftyp(1000)))).isInstanceOf(AppException.class)
                .hasMessage("Unsupported video format");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    void UploadVideo_UTCID10() {
        byte[] avi = ascii(1000, 8, "AVI ", ascii(1000, 0, "RIFF", null));
        assertThatThrownBy(() -> mediaService.uploadVideo(file("clip.avi", "video/avi", avi))).isInstanceOf(AppException.class)
                .hasMessage("Only valid MP4, MOV, and WebM videos are supported");
        verify(mediaRepository, never()).save(any());
    }

    private Media stored(MediaStatus status) {
        Media media = Media.builder().id(UUID.randomUUID()).type(MediaType.IMAGE).status(status).url("https://cdn.example.com/media/images/a.jpg").uploadedBy(uploaderId).build();
        when(mediaRepository.findById(media.getId())).thenReturn(Optional.of(media));
        return media;
    }

    @Test
    void DeleteMedia_UTCID01() {
        Media media = stored(MediaStatus.TEMP);
        assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(mediaRepository).saveAndFlush(media);
        verify(cleanupService).deleteIfTempOrDeleting(media.getId());
    }

    @Test
    void DeleteMedia_UTCID02() {
        Media media = stored(MediaStatus.DELETING);
        assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(cleanupService).deleteIfTempOrDeleting(media.getId());
    }

    @Test
    void DeleteMedia_UTCID03() {
        Media media = stored(MediaStatus.TEMP);
        when(cleanupService.deleteIfTempOrDeleting(media.getId())).thenThrow(new RuntimeException("R2 down"));
        assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
        assertThat(media.getStatus()).isEqualTo(MediaStatus.DELETING);
    }

    @Test
    void DeleteMedia_UTCID04() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> mediaService.deleteMedia(id)).isInstanceOf(AppException.class).hasMessage("Media not found: " + id);
    }

    @Test
    void DeleteMedia_UTCID05() {
        Media media = stored(MediaStatus.ATTACHED);
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Cannot delete media that is in use");
        verify(mediaRepository, never()).saveAndFlush(any());
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void DeleteMedia_UTCID06() {
        Media media = stored(MediaStatus.TEMP);
        TestAuth.login(UUID.randomUUID(), "ROLE_CUSTOMER");
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(media.getStatus()).isEqualTo(MediaStatus.TEMP);
        verify(mediaRepository, never()).saveAndFlush(any());
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void DeleteMedia_UTCID07() {
        Media media = stored(MediaStatus.TEMP);
        media.setUploadedBy(null);
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void DeleteMedia_UTCID08() {
        for (String role : List.of("ROLE_ADMIN", "ROLE_MANAGER")) {
            Media media = stored(MediaStatus.TEMP);
            TestAuth.login(UUID.randomUUID(), role);
            assertThat(mediaService.deleteMedia(media.getId()).getStatus()).isEqualTo(MediaStatus.DELETING);
            verify(cleanupService).deleteIfTempOrDeleting(media.getId());
        }
    }

    @Test
    void DeleteMedia_UTCID09() {
        Media media = stored(MediaStatus.ATTACHED);
        TestAuth.login(UUID.randomUUID(), "ROLE_ADMIN");
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Cannot delete media that is in use");
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void DeleteMedia_UTCID10() {
        Media media = stored(MediaStatus.TEMP);
        TestAuth.login(UUID.randomUUID(), "ROLE_BAKER_STAFF");
        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void deleteMedia_rejectsProductImageStillMarkedTemp() {
        Media media = stored(MediaStatus.TEMP);
        when(mediaRepository.isReferencedByProduct(media.getUrl())).thenReturn(true);

        assertThatThrownBy(() -> mediaService.deleteMedia(media.getId()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Cannot delete media that is in use");
        verify(mediaRepository, never()).saveAndFlush(any());
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void UploadImages_RecordsUploader() {
        ArgumentCaptor<Media> saved = ArgumentCaptor.forClass(Media.class);
        mediaService.uploadImages(List.of(file("a.jpg", "image/jpeg", jpeg(1000))));
        verify(mediaRepository).save(saved.capture());
        assertThat(saved.getValue().getUploadedBy()).isEqualTo(uploaderId);
    }

    @Test
    void UploadVideo_RecordsUploader() {
        ArgumentCaptor<Media> saved = ArgumentCaptor.forClass(Media.class);
        mediaService.uploadVideo(file("clip.mp4", "video/mp4", ftyp(1000)));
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

    @Test
    void DeleteMediaIfTempOrDeleting_UTCID01() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isTrue();
        verify(storage).delete(R2BucketType.PUBLIC, "media/images/a.jpg");
        verify(mediaRepository).delete(media);
    }

    @Test
    void DeleteMediaIfTempOrDeleting_UTCID02() {
        Media media = storedWithUrl(MediaStatus.DELETING, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isTrue();
        verify(mediaRepository).delete(media);
    }

    @Test
    void DeleteMediaIfTempOrDeleting_UTCID03() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com/").deleteIfTempOrDeleting(media.getId())).isTrue();
        verify(storage).delete(R2BucketType.PUBLIC, "media/images/a.jpg");
    }

    @Test
    void DeleteMediaIfTempOrDeleting_UTCID04() {
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(UUID.randomUUID())).isFalse();
        verify(storage, never()).delete(any(), any());
    }

    @Test
    void DeleteMediaIfTempOrDeleting_UTCID05() {
        Media media = storedWithUrl(MediaStatus.ATTACHED, "https://cdn.example.com/media/images/a.jpg");
        assertThat(cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId())).isFalse();
        verify(storage, never()).delete(any(), any());
        verify(mediaRepository, never()).delete(any());
    }

    @Test
    void DeleteMediaIfTempOrDeleting_UTCID06() {
        Media media = storedWithUrl(MediaStatus.TEMP, "https://other.com/a.jpg");
        assertThatThrownBy(() -> cleanup("https://cdn.example.com").deleteIfTempOrDeleting(media.getId()))
                .isInstanceOf(IllegalStateException.class).hasMessage("URL không thuộc R2 public URL: https://other.com/a.jpg");
        verify(mediaRepository, never()).delete(any());
    }

    private final MediaCleanupScheduler scheduler = new MediaCleanupScheduler(mediaRepository, cleanupService);

    @Test
    void cleanup_preservesAndRepairsReferencedProductImage() {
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

    @Test
    void RunMediaCleanup_UTCID01() {
        List<UUID> batch = ids(3);
        when(mediaRepository.findCleanupIds(eq(MediaStatus.TEMP), eq(MediaStatus.DELETING), any(), any())).thenReturn(batch, List.of());
        when(cleanupService.deleteIfTempOrDeleting(any())).thenReturn(true);
        scheduler.run();
        verify(cleanupService, times(3)).deleteIfTempOrDeleting(any());
    }

    @Test
    void RunMediaCleanup_UTCID02() {
        when(mediaRepository.findCleanupIds(eq(MediaStatus.TEMP), eq(MediaStatus.DELETING), any(), any())).thenReturn(ids(100), ids(50), List.of());
        when(cleanupService.deleteIfTempOrDeleting(any())).thenReturn(true);
        scheduler.run();
        verify(cleanupService, times(150)).deleteIfTempOrDeleting(any());
        verify(mediaRepository, times(3)).findCleanupIds(any(), any(), any(), any());
    }

    @Test
    void RunMediaCleanup_UTCID03() {
        when(mediaRepository.findCleanupIds(any(), any(), any(), any())).thenReturn(List.of());
        scheduler.run();
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
    }

    @Test
    void RunMediaCleanup_UTCID04() {
        when(mediaRepository.findCleanupIds(any(), any(), any(), any())).thenReturn(ids(2));
        when(cleanupService.deleteIfTempOrDeleting(any())).thenThrow(new RuntimeException("R2 down"));
        scheduler.run();
        verify(mediaRepository, times(1)).findCleanupIds(any(), any(), any(), any());
        verify(cleanupService, times(2)).deleteIfTempOrDeleting(any());
    }

    @Test
    void RunMediaCleanup_UTCID05() {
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
    void cleanupScheduler_continuesAfterBatchOfPreservedImages() {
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
