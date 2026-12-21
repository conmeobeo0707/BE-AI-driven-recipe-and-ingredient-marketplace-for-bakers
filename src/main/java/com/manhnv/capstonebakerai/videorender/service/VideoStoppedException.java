package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException;
import com.manhnv.capstonebakerai.videorender.enums.VideoRenderFailureCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

/**
 * A video is given up on before it is rendered, rather than made with parts missing. The reason is shown to the
 * user, so it is in Vietnamese and says what to do.
 */
@Getter
public class VideoStoppedException extends ResponseStatusException {

    /** Stored on the failed render, so the app can tell the reasons apart without reading the text. */
    private final VideoRenderFailureCode failureCode;

    private VideoStoppedException(HttpStatus status, String reason, Throwable cause, VideoRenderFailureCode failureCode) {
        super(status, reason, cause);
        this.failureCode = failureCode;
    }

    /** Groq could not design the video or write its script. */
    public static VideoStoppedException scriptFailed(Throwable cause) {
        return new VideoStoppedException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI viết kịch bản đang quá tải hoặc gặp lỗi. Vui lòng tạo lại video sau ít phút.", cause,
                VideoRenderFailureCode.SCRIPT_GENERATION_FAILED);
    }

    /** @param needed credits the video still had to spend; null when unknown */
    public static VideoStoppedException noCredits(Double needed, InsufficientCreditsException cause) {
        StringBuilder reason = new StringBuilder("Shotstack không đủ credit để tạo video");
        if (needed != null && needed > 0) reason.append(": cần thêm khoảng ").append(credits(needed)).append(" credit");
        if (cause.getAvailable() != null) {
            reason.append(needed != null && needed > 0 ? ", hiện còn " : ": hiện còn ").append(credits(cause.getAvailable()));
        }
        return new VideoStoppedException(HttpStatus.PAYMENT_REQUIRED,
                reason.append(". Vui lòng nạp credit rồi tạo lại video.").toString(), cause,
                VideoRenderFailureCode.RENDER_CREDIT_EXHAUSTED);
    }

    private static String credits(double value) {
        return String.format(Locale.forLanguageTag("vi"), "%.2f", value);
    }
}
