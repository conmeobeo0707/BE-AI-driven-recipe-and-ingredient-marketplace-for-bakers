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
    VIDEO_RENDER_NOT_FOUND("No video render found for this recipe", HttpStatus.NOT_FOUND),

    // AI clip library (Manager, Baker Staff)
    VIDEO_CLIP_LIBRARY_DISABLED("AI video clips are turned off", HttpStatus.CONFLICT),
    VIDEO_CLIP_IN_PROGRESS("This clip is already being generated", HttpStatus.CONFLICT),
    VIDEO_CLIP_NOT_FOUND("Video clip not found", HttpStatus.NOT_FOUND),
    VIDEO_CLIP_RETAKE_LIMIT_REACHED("This clip was already retaken several times, please send a new prompt", HttpStatus.BAD_REQUEST),
    VIDEO_CLIP_GENERATING("This clip is being generated, please try again later", HttpStatus.CONFLICT),
    VIDEO_CLIP_IN_USE("Clips cannot be deleted while a video is being made, please try again later", HttpStatus.CONFLICT);

    private final String message;
    private final HttpStatus httpStatus;
}
