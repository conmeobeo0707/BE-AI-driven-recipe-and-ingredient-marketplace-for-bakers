package com.manhnv.capstonebakerai.support.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.support.exception.SupportErrorCode;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class SupportFileServiceImpl implements SupportFileService {

    static long MAX_SIZE = 5 * 1024 * 1024;
    static Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    R2StorageService r2StorageService;

    @Override
    public String upload(UUID userId, String folder, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(SupportErrorCode.FILE_REQUIRED);
        }
        if (file.getSize() > MAX_SIZE) {
            throw new AppException(SupportErrorCode.FILE_TOO_LARGE);
        }
        String contentType = file.getContentType();
        String extension = contentType == null ? null : EXTENSIONS.get(contentType);
        if (extension == null) {
            throw new AppException(SupportErrorCode.INVALID_FILE_TYPE);
        }

        String key = prefix(userId, folder) + UUID.randomUUID() + "." + extension;
        try {
            r2StorageService.upload(R2BucketType.PUBLIC, key, file.getBytes(), contentType);
        } catch (IOException | RuntimeException e) {
            throw new AppException(SupportErrorCode.FILE_STORAGE_FAILED);
        }
        return r2StorageService.publicUrl(key);
    }

    @Override
    public void requireOwned(UUID userId, String folder, String url) {
        String base = r2StorageService.publicUrl(prefix(userId, folder));
        if (url == null || !url.startsWith(base)
                || !url.substring(base.length()).matches("[0-9a-f-]{36}\\.(jpg|png|webp)")) {
            throw new AppException(SupportErrorCode.INVALID_FILE_URL);
        }
    }

    private String prefix(UUID userId, String folder) {
        return "support/" + folder + "/" + userId + "/";
    }
}
