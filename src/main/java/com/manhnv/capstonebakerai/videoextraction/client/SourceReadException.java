package com.manhnv.capstonebakerai.videoextraction.client;

import java.io.IOException;

/**
 * Marks a failure while reading the video from R2, so it is not mistaken for a Gemini failure
 * when it surfaces through the HTTP client used to upload to Gemini.
 */
public class SourceReadException extends IOException {

    public SourceReadException(String message) {
        super(message);
    }

    public SourceReadException(Throwable cause) {
        super("Could not read the video from storage: " + cause.getMessage(), cause);
    }
}
