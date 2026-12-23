
package com.manhnv.capstonebakerai.media.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.dto.request.CreateVideoUploadRequest;
import com.manhnv.capstonebakerai.media.dto.response.MediaResponse;
import com.manhnv.capstonebakerai.media.dto.response.VideoUploadUrlResponse;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.mapper.MediaMapper;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.exception.MediaErrorCode;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.MediaService;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.media.service.R2StorageService.PresignedUpload;
import com.manhnv.capstonebakerai.media.service.R2StorageService.StoredObject;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.http.ContentStreamProvider;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaServiceImpl implements MediaService {

    private static final int MAX_IMAGE_COUNT = 10;

    // The image and video signatures checked below all sit within the first 12 bytes.
    private static final int HEADER_BYTES = 12;

    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final long MAX_VIDEO_SIZE = 100L * 1024 * 1024;

    private static final long MAX_IMAGE_TOTAL_SIZE = 25L * 1024 * 1024;

    private static final Set<String> MEDIA_MODERATOR_ROLES = Set.of("ROLE_ADMIN", "ROLE_MANAGER");

    private static final DetectedFile MP4 = new DetectedFile("mp4", "video/mp4");
    private static final DetectedFile MOV = new DetectedFile("mov", "video/quicktime");
    private static final DetectedFile WEBM = new DetectedFile("webm", "video/webm");

    private static final Pattern VIDEO_UPLOAD_ID = Pattern.compile("[0-9a-f-]{36}\\.(mp4|mov|webm)");

    private final R2StorageService storageService;
    private final MediaRepository mediaRepository;
    private final MediaCleanupService cleanupService;

    @Override
    @Transactional
    public List<MediaResponse> uploadImages(List<MultipartFile> files) {
        requireFiles(
                files,
                MAX_IMAGE_COUNT,
                MAX_IMAGE_SIZE,
                MAX_IMAGE_TOTAL_SIZE
        );
        List<PreparedFile> preparedFiles = prepareImages(files);
        return uploadPreparedFiles(
                preparedFiles,
                MediaType.IMAGE,
                "images"
        );
    }

    @Override
    public VideoUploadUrlResponse createVideoUpload(CreateVideoUploadRequest request) {
        validateActualSize(request.size(), MAX_VIDEO_SIZE);
        DetectedFile declared = declaredVideo(request.contentType(), request.fileName());
        String uploadId = UUID.randomUUID() + "." + declared.extension();
        PresignedUpload upload = storageService.createUploadUrl(
                R2BucketType.PRIVATE,
                pendingVideoKey(uploadId),
                declared.contentType(),
                request.size()
        );
        return new VideoUploadUrlResponse(
                uploadId,
                upload.url().toString(),
                declared.contentType(),
                upload.expiresAt()
        );
    }

    /**
     * The checked file is copied to a new public key, because the upload URL can still overwrite the pending one
     * until it expires. The pending file is kept so the client can retry; an R2 lifecycle rule on
     * {@code uploads/} removes it.
     */
    @Override
    public MediaResponse completeVideoUpload(String uploadId) {
        if (!VIDEO_UPLOAD_ID.matcher(uploadId).matches()) {
            throw new AppException(MediaErrorCode.VIDEO_UPLOAD_NOT_FOUND);
        }
        String pendingKey = pendingVideoKey(uploadId);
        StoredObject pending = storageService.find(R2BucketType.PRIVATE, pendingKey)
                .orElseThrow(() -> new AppException(MediaErrorCode.VIDEO_UPLOAD_NOT_FOUND));
        validateActualSize(pending.size(), MAX_VIDEO_SIZE);
        DetectedFile detected = detectVideo(
                storageService.readFirstBytes(R2BucketType.PRIVATE, pendingKey, pending.etag(), HEADER_BYTES),
                extension(uploadId)
        );

        String key = "media/videos/" + UUID.randomUUID() + "." + detected.extension();
        try {
            storageService.copy(
                    R2BucketType.PRIVATE, pendingKey, pending.etag(),
                    R2BucketType.PUBLIC, key, detected.contentType()
            );
            return saveTempMedia(MediaType.VIDEO, key, SecurityUtils.getCurrentUserId());
        } catch (RuntimeException exception) {
            cleanupUploadedFiles(List.of(key));
            throw exception;
        }
    }

    // The user ID in the key means a user can only complete their own uploads.
    private static String pendingVideoKey(String uploadId) {
        return "uploads/videos/" + SecurityUtils.getCurrentUserId() + "/" + uploadId;
    }

    @Override
    public MediaResponse deleteMedia(UUID id) {
        Media media = mediaRepository.findById(id)
                .orElseThrow(() -> new AppException(MediaErrorCode.MEDIA_NOT_FOUND));
        if (!canDeleteAnyMedia() && !SecurityUtils.getCurrentUserId().equals(media.getUploadedBy())) {
            throw new AccessDeniedException("Only the uploader can delete this media");
        }
        if (media.getStatus() == MediaStatus.ATTACHED
                || (media.getUrl() != null && mediaRepository.isReferencedByProduct(media.getUrl()))) {
            throw new AppException(MediaErrorCode.MEDIA_IN_USE);
        }

        media.setStatus(MediaStatus.DELETING);
        mediaRepository.saveAndFlush(media);

        try {
            cleanupService.deleteIfTempOrDeleting(id);
        } catch (Exception e) {
            log.warn("Chưa xóa được media {}; scheduler 3h sáng sẽ retry", id, e);
        }

        return MediaMapper.toDTO(media, MediaStatus.DELETING);
    }

    private static boolean canDeleteAnyMedia() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> MEDIA_MODERATOR_ROLES.contains(a.getAuthority()));
    }

    private List<PreparedFile> prepareImages(List<MultipartFile> files) {
        List<PreparedFile> preparedFiles = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                long size = file.getSize();
                validateActualSize(size, MAX_IMAGE_SIZE);

                DetectedFile detected = detectImage(readHeader(file));
                preparedFiles.add(new PreparedFile(file, size, detected));
            } catch (IOException exception) {
                log.warn("Could not read file {}", file.getOriginalFilename(), exception);
                throw new AppException(MediaErrorCode.FILE_READ_FAILED);
            }
        }
        return preparedFiles;
    }

    private List<MediaResponse> uploadPreparedFiles(List<PreparedFile> files, MediaType mediaType, String directory) {
        UUID uploaderId = SecurityUtils.getCurrentUserId();
        List<String> uploadedKeys = new ArrayList<>();
        boolean synchronizationActive =
                TransactionSynchronizationManager.isSynchronizationActive();
        if (synchronizationActive) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            if (status != STATUS_COMMITTED) {
                                cleanupUploadedFiles(uploadedKeys);
                            }
                        }
                    }
            );
        }
        try {
            List<MediaResponse> responses = new ArrayList<>();
            for (PreparedFile file : files) {
                responses.add(upload(
                        file,
                        mediaType,
                        directory,
                        uploadedKeys,
                        uploaderId
                ));
            }
            return responses;
        } catch (RuntimeException exception) {
            if (!synchronizationActive) {
                cleanupUploadedFiles(uploadedKeys);
            }
            throw exception;
        }
    }

    private MediaResponse upload(PreparedFile file, MediaType mediaType, String directory,
                                 List<String> uploadedKeys, UUID uploaderId) {
        DetectedFile detected = file.detected();
        String key = "media/" + directory + "/"
                + UUID.randomUUID() + "."
                + detected.extension();
        uploadedKeys.add(key);
        // A new stream per SDK attempt keeps the SDK's retries working; the previous one is closed on retry
        // and the SDK closes the last one.
        storageService.upload(
                R2BucketType.PUBLIC,
                key,
                ContentStreamProvider.fromInputStreamSupplier(() -> openContent(file.source())),
                file.size(),
                detected.contentType()
        );
        return saveTempMedia(mediaType, key, uploaderId);
    }

    private MediaResponse saveTempMedia(MediaType mediaType, String key, UUID uploaderId) {
        Media media = mediaRepository.save(
                Media.builder()
                        .status(MediaStatus.TEMP)
                        .tempSince(Instant.now())
                        .type(mediaType)
                        .url(storageService.publicUrl(key))
                        .uploadedBy(uploaderId)
                        .build()
        );
        return MediaMapper.toDTO(media);
    }

    private void cleanupUploadedFiles(List<String> objectKeys) {
        for (String key : objectKeys) {
            try {
                storageService.delete(R2BucketType.PUBLIC, key);
            } catch (RuntimeException exception) {
                log.error(
                        "Failed to clean up uploaded media from R2: {}",
                        key,
                        exception
                );
            }
        }
    }

    private void requireFiles(List<MultipartFile> files, int maxCount, long maxFileSize, long maxTotalSize) {
        if (files == null || files.isEmpty()) {
            throw new AppException(MediaErrorCode.FILE_REQUIRED);
        }
        if (files.size() > maxCount) {
            throw new AppException(MediaErrorCode.TOO_MANY_FILES);
        }
        long totalSize = 0;

        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                throw new AppException(MediaErrorCode.FILE_REQUIRED);
            }

            long size = file.getSize();
            if (size > maxFileSize) {
                throw new AppException(MediaErrorCode.FILE_TOO_LARGE);
            }
            if (size > maxTotalSize - totalSize) {
                throw new AppException(MediaErrorCode.TOTAL_SIZE_EXCEEDED);
            }
            totalSize += size;
        }
    }

    private static InputStream openContent(MultipartFile file) {
        try {
            return file.getInputStream();
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not read uploaded file: " + file.getOriginalFilename(), exception);
        }
    }

    private static byte[] readHeader(MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(HEADER_BYTES);
        }
    }

    private void validateActualSize(long size, long maxFileSize) {
        if (size <= 0) {
            throw new AppException(MediaErrorCode.FILE_REQUIRED);
        }
        if (size > maxFileSize) {
            throw new AppException(MediaErrorCode.FILE_TOO_LARGE);
        }
    }

    private DetectedFile detectImage(byte[] bytes) {
        if (startsWith(bytes, 0xFF, 0xD8, 0xFF)) {
            return new DetectedFile("jpg", "image/jpeg");
        }

        if (startsWith(
                bytes,
                0x89, 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A
        )) {
            return new DetectedFile("png", "image/png");
        }

        if (bytes.length >= 12
                && ascii(bytes, 0, 4).equals("RIFF")
                && ascii(bytes, 8, 4).equals("WEBP")) {
            return new DetectedFile("webp", "image/webp");
        }

        throw new AppException(MediaErrorCode.INVALID_IMAGE_TYPE);
    }

    /** What the client says the file is; the content is only checked once it has been uploaded. */
    private DetectedFile declaredVideo(String contentType, String filename) {
        String mime = contentType == null
                ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        String type = mime.isEmpty() || mime.equals("application/octet-stream")
                ? extension(filename)
                : mime;
        return switch (type) {
            // Some clients label MOV files as MP4, so the .mov extension wins.
            case "video/mp4", "video/x-m4v" -> extension(filename).equals("mov") ? MOV : MP4;
            case "mp4", "m4v" -> MP4;
            case "video/quicktime", "mov" -> MOV;
            case "video/webm", "webm" -> WEBM;
            default -> throw new AppException(MediaErrorCode.INVALID_VIDEO_TYPE);
        };
    }

    private DetectedFile detectVideo(byte[] bytes, String declaredExtension) {
        if (startsWith(bytes, 0x1A, 0x45, 0xDF, 0xA3)) {
            return WEBM;
        }
        // MP4 and MOV share this signature, so the declared extension tells them apart.
        if (bytes.length >= 12
                && ascii(bytes, 4, 4).equals("ftyp")) {
            return declaredExtension.equals(MOV.extension()) ? MOV : MP4;
        }
        throw new AppException(MediaErrorCode.INVALID_VIDEO_TYPE);
    }

    private boolean startsWith(byte[] bytes, int... signature) {
        if (bytes.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private String ascii(byte[] bytes, int offset, int length) {
        return new String(
                bytes,
                offset,
                length,
                StandardCharsets.US_ASCII
        );
    }

    private String extension(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0
                ? ""
                : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private record DetectedFile(String extension, String contentType) {
    }

    private record PreparedFile(MultipartFile source, long size, DetectedFile detected) {
    }
}
