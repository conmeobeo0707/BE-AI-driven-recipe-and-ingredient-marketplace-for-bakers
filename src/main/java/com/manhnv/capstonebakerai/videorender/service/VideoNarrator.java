package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.client.GeneratedAsset;
import com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.entity.VideoCostEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Generates the voice-over before the video is built and measures it, so every part lasts exactly as long as
 * its voice. Shotstack keeps the files and answers a line it already made for free.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VideoNarrator {

    private static final int ATTEMPTS = 4;

    private final ShotstackService shotstackService;
    private final VideoCosts costs;

    @Value("${app.shotstack.tts-model:elevenlabs-turbo-v2.5}")
    private String model = "elevenlabs-turbo-v2.5";
    @Value("${app.shotstack.tts-voice:Sarah}")
    private String voice = "Sarah";
    @Value("${app.shotstack.tts-language:vi}")
    private String language = "vi";

    private Duration pause = Duration.ofSeconds(2);
    private Duration timeout = Duration.ofMinutes(3);

    /** A generated voice line and its measured length. */
    public record Voice(String url, double seconds) { }

    /**
     * One voice per text, in order; null for a line that could not be generated, measured or finished in time
     * (the render then generates it itself, timed by estimate). {@code payer} is the video they are counted for.
     *
     * @throws VideoStoppedException when Shotstack has too few credits
     */
    public List<Voice> speak(List<String> texts, VideoCosts.Payer payer) {
        Voice[] voices = new Voice[texts.size()];
        Map<Integer, String> pending = new LinkedHashMap<>();
        // Lines Shotstack charges for: not those it had already made, nor those that fail.
        Set<Integer> paid = new TreeSet<>();
        InsufficientCreditsException noCredits = null;
        try {
            for (int i = 0; i < voices.length; i++) {
                String text = texts.get(i);
                // One key for all attempts: a retry after a lost answer must not be billed again.
                String key = UUID.randomUUID().toString();
                GeneratedAsset started = retry(() -> shotstackService.generate(Map.of("asset", promptAsset(text)), key));
                if (started.done()) voices[i] = measure(started.url());
                else if (!started.failed()) {
                    pending.put(i, started.id());
                    paid.add(i);
                }
            }
        } catch (InsufficientCreditsException e) {
            noCredits = e;
        } catch (RuntimeException e) {
            // Bad key, Shotstack down: the remaining lines would fail the same way.
            log.warn("Could not generate every voice line; the others are timed by estimate", e);
        }
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!pending.isEmpty() && System.nanoTime() < deadline && sleep()) {
            for (Iterator<Map.Entry<Integer, String>> it = pending.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, String> line = it.next();
                try {
                    GeneratedAsset asset = shotstackService.getGeneration(line.getValue());
                    if (asset.done()) voices[line.getKey()] = measure(asset.url());
                    if (asset.failed()) paid.remove(line.getKey());
                    if (asset.done() || asset.failed()) it.remove();
                } catch (RuntimeException e) {
                    log.debug("Could not check voice line {} yet", line.getValue(), e);
                }
            }
        }
        if (!pending.isEmpty()) log.warn("{} voice lines were not ready in time", pending.size());
        if (!paid.isEmpty()) {
            // Charged per character, so one quote for all the lines together is enough.
            String spoken = paid.stream().map(texts::get).collect(Collectors.joining());
            costs.record(payer, VideoCostEntry.VOICE, costs.quote(Map.of("asset", promptAsset(spoken))),
                    "voice-" + UUID.randomUUID());
        }
        if (noCredits != null) throw VideoStoppedException.noCredits(null, noCredits);
        return Arrays.asList(voices);
    }

    /** The audio asset that makes Shotstack read {@code text}. */
    public Map<String, Object> promptAsset(String text) {
        return Map.of("type", "audio", "prompt", text, "model", model,
                "options", Map.of("voice", voice, "language", language));
    }

    private Voice measure(String url) {
        try {
            double seconds = retry(() -> shotstackService.mediaSeconds(url));
            return seconds > 0 ? new Voice(url, seconds) : null;
        } catch (RuntimeException e) {
            log.warn("Could not measure a voice line", e);
            return null;
        }
    }

    /** Tries again when Shotstack is rate limiting or briefly unavailable. */
    private <T> T retry(Supplier<T> call) {
        for (int attempt = 1; ; attempt++) {
            try {
                return call.get();
            } catch (RuntimeException e) {
                boolean temporary = e.getCause() instanceof RestClientResponseException http
                        && (http.getStatusCode().value() == 429 || http.getStatusCode().is5xxServerError());
                if (!temporary || attempt >= ATTEMPTS || !sleep()) throw e;
            }
        }
    }

    private boolean sleep() {
        try {
            Thread.sleep(pause.toMillis());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
