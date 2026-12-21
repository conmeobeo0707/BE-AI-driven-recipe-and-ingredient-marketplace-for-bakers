package com.manhnv.capstonebakerai.videorender.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Errors returned at once by the recipe video API. Failures found later in the background are {@code VideoRenderFailureCode}. */
@Getter
@AllArgsConstructor
public enum VideoRenderErrorCode implements ErrorCode {

    VIDEO_RENDER_IN_PROGRESS("A video is already being rendered for this recipe", HttpStatus.CONFLICT),
    VIDEO_RENDER_BUSY("Too many videos are being prepared, please try again later", HttpStatus.SERVICE_UNAVAILABLE),
    VIDEO_RENDER_ACCESS_DENIED("Only the recipe owner can create or cancel its video", HttpStatus.FORBIDDEN),
    VIDEO_RENDER_NOT_FOUND("No video render found for this recipe", HttpStatus.NOT_FOUND);

    private final String message;
    private final HttpStatus httpStatus;
}
