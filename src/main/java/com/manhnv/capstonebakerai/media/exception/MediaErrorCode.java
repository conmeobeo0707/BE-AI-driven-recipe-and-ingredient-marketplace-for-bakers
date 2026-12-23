package com.manhnv.capstonebakerai.media.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
@Getter
public enum MediaErrorCode implements ErrorCode {
    MEDIA_NOT_FOUND("Không tìm thấy media", HttpStatus.NOT_FOUND),
    MEDIA_IN_USE("Media đang được sử dụng", HttpStatus.CONFLICT),
    FILE_REQUIRED("Vui lòng chọn file", HttpStatus.BAD_REQUEST),
    TOO_MANY_FILES("Tối đa 10 ảnh mỗi lần", HttpStatus.BAD_REQUEST),
    FILE_TOO_LARGE("Ảnh tối đa 5MB, video tối đa 100MB", HttpStatus.BAD_REQUEST),
    TOTAL_SIZE_EXCEEDED( "Tổng dung lượng ảnh tối đa 25MB", HttpStatus.BAD_REQUEST),
    FILE_READ_FAILED("Không đọc được file", HttpStatus.BAD_REQUEST),
    VIDEO_UPLOAD_NOT_FOUND("Không tìm thấy video đã upload, vui lòng upload lại", HttpStatus.NOT_FOUND),
    INVALID_IMAGE_TYPE("Chỉ hỗ trợ JPEG, PNG, WEBP", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    INVALID_VIDEO_TYPE("Chỉ hỗ trợ MP4, MOV, WEBM", HttpStatus.UNSUPPORTED_MEDIA_TYPE);

    private final String message;
    private final HttpStatus httpStatus;
}

