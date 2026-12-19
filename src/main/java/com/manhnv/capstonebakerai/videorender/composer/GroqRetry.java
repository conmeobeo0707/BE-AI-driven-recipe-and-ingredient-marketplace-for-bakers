package com.manhnv.capstonebakerai.videorender.composer;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Callable;

/**
 * Sends a Groq request again when the per-minute limit is reached or Groq is briefly down. Videos are planned in
 * the background, so waiting is better than a video without the recipe's own clips and script.
 */
@Slf4j
final class GroqRetry {

    private static final int ATTEMPTS = 4;
    private static final long DEFAULT_WAIT_SECONDS = 15;
    /** A longer wait means the daily limit is used up: give up at once. */
    private static final long MAX_WAIT_SECONDS = 90;

    /** Replaced by tests. */
    interface Pause {
        void sleep(Duration time) throws InterruptedException;
    }

    private GroqRetry() { }

    static HttpResponse<String> send(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        return send(client, request, Thread::sleep);
    }

    static HttpResponse<String> send(HttpClient client, HttpRequest request, Pause pause)
            throws IOException, InterruptedException {
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status / 100 == 2) return response;
            long wait = waitSeconds(response);
            if ((status != 429 && status / 100 != 5) || attempt == ATTEMPTS || wait > MAX_WAIT_SECONDS) {
                throw new IllegalStateException("Groq returned HTTP " + status);
            }
            log.info("Groq returned HTTP {}, trying again in {} seconds", status, wait);
            pause.sleep(Duration.ofSeconds(wait));
        }
    }

    /** Asks again once after any failure: a timeout or an unreadable answer is usually gone the next time. */
    static <T> T twice(Callable<T> call) throws Exception {
        try {
            return call.call();
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Groq call failed, asking once more: {}", e.toString());
            return call.call();
        }
    }

    private static long waitSeconds(HttpResponse<String> response) {
        try {
            return response.headers().firstValue("retry-after")
                    .map(value -> (long) Math.ceil(Double.parseDouble(value.trim())) + 1).orElse(DEFAULT_WAIT_SECONDS);
        } catch (NumberFormatException e) {
            return DEFAULT_WAIT_SECONDS;
        }
    }
}
