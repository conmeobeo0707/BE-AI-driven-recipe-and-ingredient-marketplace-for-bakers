package com.manhnv.capstonebakerai.videorender.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** AI action clips shown on recipe video step slides ({@code app.video-clip.*}). */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.video-clip")
public class VideoClipProperties {

    /** Turns the AI clips off: step slides then keep their SVG illustration and no credits are spent. */
    private boolean enabled = true;

    /** Shotstack generation model id (see {@code GET /models}), e.g. the PixVerse text-to-video model. */
    private String model = "pixverse-v6-text-to-video";

    /**
     * Clip length in seconds when the voice-over script gives none (template narration, warm-up). With a script,
     * each clip is generated as long as the script's line it is shown under, kept within the bounds below.
     */
    private int lengthSeconds = 5;

    /** Shortest and longest clip the script may ask for (PixVerse v6 accepts 1 to 15 whole seconds). */
    private int minLengthSeconds = 3;
    private int maxLengthSeconds = 10;

    /** Model options; a blank value is left out of the request (models reject options they don't know). */
    private String resolution = "360p";
    private String aspectRatio = "16:9";
    private Boolean generateAudio = false;

    /** Playback speed of the clips in the video (below 1 = slow motion); 1 or blank leaves it out. */
    private double playbackSpeed = 0.8;

    /**
     * Slowest a clip may play to fill a narration segment longer than it (a reused library clip made shorter for
     * another recipe); past this another angle of the action is shown, then it plays again.
     */
    private double minPlaybackSpeed = 0.7;

    /** Most generation attempts per clip before it is given up on. */
    private int maxAttempts = 3;

    /** A clip still generating after this many minutes is marked FAILED. */
    private int generationTimeoutMinutes = 30;

    /** A render waiting for clips longer than this is built anyway, with the clips that are ready. */
    private int renderWaitMinutes = 40;
}
