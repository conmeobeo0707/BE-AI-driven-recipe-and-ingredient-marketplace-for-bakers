package com.manhnv.capstonebakerai.media.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum MediaErrorCode implements ErrorCode {

    FILES_REQUIRED(
            "Files are required and cannot be empty",
            HttpStatus.BAD_REQUEST
    ),

    TOO_MANY_FILES(
            "Too many files",
            HttpStatus.BAD_REQUEST
    ),

    FILE_TOO_LARGE(
            "File exceeds the maximum allowed size",
            HttpStatus.PAYLOAD_TOO_LARGE
    ),

    FILE_UNREADABLE(
            "Could not read uploaded file",
            HttpStatus.BAD_REQUEST
    ),

    UNSUPPORTED_IMAGE_TYPE(
            "Only valid JPEG, PNG, and WebP images are supported",
            HttpStatus.UNSUPPORTED_MEDIA_TYPE
    ),

    UNSUPPORTED_VIDEO_TYPE(
            "Only valid MP4, MOV, and WebM videos are supported",
            HttpStatus.UNSUPPORTED_MEDIA_TYPE
    ),

    MEDIA_NOT_FOUND(
            "Media not found",
            HttpStatus.NOT_FOUND
    ),

    MEDIA_IN_USE(
            "Cannot delete media that is in use",
            HttpStatus.CONFLICT
    );

    private final String message;

    private final HttpStatus httpStatus;
}
