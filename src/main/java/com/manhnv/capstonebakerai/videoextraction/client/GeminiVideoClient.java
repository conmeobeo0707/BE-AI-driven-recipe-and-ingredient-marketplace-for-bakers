package com.manhnv.capstonebakerai.videoextraction.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class GeminiVideoClient {

    private static final String BASE_URL = "https://generativelanguage.googleapis.com";
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(2);

    /** Block and finish reasons caused by the video itself; the customer is not refunded for these. */
    private static final Set<String> CONTENT_REFUSALS =
            Set.of("SAFETY", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "IMAGE_SAFETY");

    private final RecipeVideoExtractionProperties properties;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * Streams the video to Gemini and extracts the recipe. The caller owns the stream and must close it.
     *
     * @param stillWanted asked before every model call
     * @throws ExtractionCancelledException when {@code stillWanted} says no
     */
    public RawExtractedRecipe extractRecipe(R2SourceStream video, String mimeType, String prompt,
                                            BooleanSupplier stillWanted) {
        GeminiFile file = null;
        try {
            file = upload(video, mimeType);
            file = waitUntilActive(file);
            requireAllowedDuration(file);
            String json = generateWithRetry(file, prompt, stillWanted);
            return objectMapper.readValue(json, RawExtractedRecipe.class);
        } catch (RetryableStatusException exception) {
            throw new AppException(exception.status == 429
                    ? RecipeVideoExtractionErrorCode.AI_QUOTA_EXCEEDED
                    : RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        } catch (HttpTimeoutException exception) {
            log.warn("Gemini recipe extraction timed out");
            throw new AppException(RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        } catch (IOException | UncheckedIOException exception) {
            if (video.failed() || readingSourceFailed(exception)) {
                log.warn("Could not read the video from storage while uploading to Gemini ({} of {} bytes): {}",
                        video.bytesRead(), video.contentLength(), exception.getMessage());
                throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
            }
            log.warn("Gemini recipe extraction connection failed: {}", exception.getMessage());
            throw new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        } catch (JacksonException exception) {
            log.warn("Gemini recipe extraction returned invalid JSON: {}", exception.getOriginalMessage());
            throw new AppException(RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        } finally {
            if (file != null) {
                deleteQuietly(file.name());
            }
        }
    }

    // HttpClient may wrap the stream's exception in other exceptions, so the whole cause chain is checked.
    private static boolean readingSourceFailed(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SourceReadException) {
                return true;
            }
        }
        return false;
    }

    private GeminiFile upload(R2SourceStream video, String mimeType) throws IOException, InterruptedException {
        long contentLength = video.contentLength();
        HttpRequest start = baseRequest(URI.create(BASE_URL + "/upload/v1beta/files"), Duration.ofSeconds(30))
                .header("X-Goog-Upload-Protocol", "resumable")
                .header("X-Goog-Upload-Command", "start")
                .header("X-Goog-Upload-Header-Content-Length", String.valueOf(contentLength))
                .header("X-Goog-Upload-Header-Content-Type", mimeType)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(Map.of("file", Map.of("display_name", "recipe-video")))))
                .build();
        HttpResponse<String> startResponse = httpClient.send(start, HttpResponse.BodyHandlers.ofString());
        ensureSuccess(startResponse, "start upload");
        String uploadUrl = startResponse.headers().firstValue("x-goog-upload-url")
                .orElseThrow(() -> {
                    log.warn("Gemini upload start returned no upload URL");
                    return new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
                });

        HttpRequest upload = baseRequest(URI.create(uploadUrl), Duration.ofMinutes(5))
                .header("X-Goog-Upload-Offset", "0")
                .header("X-Goog-Upload-Command", "upload, finalize")
                // fromPublisher with a length sends Content-Length, which the resumable upload needs.
                .POST(HttpRequest.BodyPublishers.fromPublisher(
                        HttpRequest.BodyPublishers.ofInputStream(() -> video), contentLength))
                .build();
        HttpResponse<String> uploadResponse = httpClient.send(upload, HttpResponse.BodyHandlers.ofString());
        ensureSuccess(uploadResponse, "upload");
        FileEnvelope envelope = objectMapper.readValue(uploadResponse.body(), FileEnvelope.class);
        if (video.bytesRead() < contentLength) {
            if (envelope != null && envelope.file() != null && envelope.file().name() != null) {
                deleteQuietly(envelope.file().name());
            }
            throw new SourceReadException("Upload finished after reading only "
                    + video.bytesRead() + " of " + contentLength + " bytes from storage");
        }
        if (envelope == null || envelope.file() == null || envelope.file().name() == null) {
            log.warn("Gemini upload returned no file");
            throw new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        }
        return envelope.file();
    }

    private GeminiFile waitUntilActive(GeminiFile file) throws IOException, InterruptedException {
        Instant deadline = Instant.now().plus(properties.getProcessingTimeout());
        GeminiFile current = file;
        while (!"ACTIVE".equals(current.state())) {
            if ("FAILED".equals(current.state())) {
                log.warn("Gemini could not process the uploaded video {}", current.name());
                throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
            }
            if (Instant.now().isAfter(deadline)) {
                throw new AppException(RecipeVideoExtractionErrorCode.AI_TIMEOUT);
            }
            Thread.sleep(POLL_INTERVAL.toMillis());
            HttpRequest get = baseRequest(URI.create(BASE_URL + "/v1beta/" + current.name()), Duration.ofSeconds(20))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(get, HttpResponse.BodyHandlers.ofString());
            ensureSuccess(response, "get file");
            current = objectMapper.readValue(response.body(), GeminiFile.class);
        }
        return current;
    }

    // Part of a second over the limit is accepted: a video cut to 10 minutes is often a few frames longer.
    private void requireAllowedDuration(GeminiFile file) {
        Duration duration = durationOf(file);
        if (duration == null) {
            log.warn("Gemini gave no usable duration for video {}, analyzing it anyway", file.name());
            return;
        }
        if (duration.toSeconds() > properties.getMaxVideoDuration().toSeconds()) {
            log.info("Video of {} is longer than {}, not analyzing it", duration, properties.getMaxVideoDuration());
            throw new AppException(RecipeVideoExtractionErrorCode.VIDEO_TOO_LONG);
        }
    }

    /** Gemini writes a duration as seconds, for example "600.5s". */
    private static Duration durationOf(GeminiFile file) {
        if (file.videoMetadata() == null || file.videoMetadata().videoDuration() == null) {
            return null;
        }
        try {
            return Duration.parse("PT" + file.videoMetadata().videoDuration().strip());
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private String generateWithRetry(GeminiFile file, String prompt, BooleanSupplier stillWanted)
            throws IOException, InterruptedException {
        List<String> models = new ArrayList<>();
        models.add(properties.getModel());
        if (properties.getFallbackModels() != null) {
            properties.getFallbackModels().stream()
                    .filter(model -> model != null && !model.isBlank() && !models.contains(model.strip()))
                    .map(String::strip)
                    .forEach(models::add);
        }
        int attemptsPerModel = Math.max(1, properties.getMaxAttemptsPerModel());

        Exception last = null;
        for (String model : models) {
            for (int attempt = 1; attempt <= attemptsPerModel; attempt++) {
                if (!stillWanted.getAsBoolean()) {
                    throw new ExtractionCancelledException();
                }
                try {
                    return generate(file, prompt, model);
                } catch (HttpTimeoutException exception) {
                    last = exception;
                    log.warn("Gemini model {} attempt {}/{} timed out, switching model",
                            model, attempt, attemptsPerModel);
                    break;
                } catch (RetryableStatusException exception) {
                    last = exception;
                    log.warn("Gemini model {} attempt {}/{} failed with HTTP {}",
                            model, attempt, attemptsPerModel, exception.status);
                    boolean moreAttempts = attempt < attemptsPerModel;
                    if (moreAttempts && exception.status != 429 && exception.status != 404
                            && exception.status != 400) {
                        Thread.sleep(properties.getRetryBackoff().multipliedBy(attempt).toMillis());
                    } else {
                        break;
                    }
                }
            }
        }
        if (last instanceof HttpTimeoutException timeout) {
            throw timeout;
        }
        throw (RetryableStatusException) last;
    }

    private String generate(GeminiFile file, String prompt, String model) throws IOException, InterruptedException {
        Map<String, Object> payload = Map.of(
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(
                                Map.of("file_data", Map.of(
                                        "mime_type", file.mimeType(),
                                        "file_uri", file.uri())),
                                Map.of("text", prompt)))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "responseSchema", RecipeExtractionPrompt.responseSchema(),
                        "mediaResolution", "MEDIA_RESOLUTION_LOW",
                        "maxOutputTokens", properties.getMaxOutputTokens()));

        HttpRequest request = baseRequest(
                URI.create(BASE_URL + "/v1beta/models/" + model + ":generateContent"),
                properties.getGenerateTimeout())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            log.warn("Gemini model {} is not available: {}", model, truncate(response.body()));
            throw new RetryableStatusException(404);
        }
        if (response.statusCode() == 400) {
            // For example a model that does not accept this maxOutputTokens; another model may.
            log.warn("Gemini model {} rejected the request: {}", model, truncate(response.body()));
            throw new RetryableStatusException(400);
        }
        ensureSuccess(response, "generateContent");

        GenerateResponse body = objectMapper.readValue(response.body(), GenerateResponse.class);
        if (body.promptFeedback() != null && body.promptFeedback().blockReason() != null) {
            log.warn("Gemini blocked the video: {}", body.promptFeedback().blockReason());
            throw new AppException(noAnswerCode(body.promptFeedback().blockReason()));
        }
        if (body.candidates() == null || body.candidates().isEmpty()) {
            throw new AppException(RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        }
        Candidate candidate = body.candidates().getFirst();
        String finishReason = candidate.finishReason();
        if (finishReason != null && !"STOP".equals(finishReason)) {
            log.warn("Gemini recipe extraction finished with {}", finishReason);
            throw new AppException(noAnswerCode(finishReason));
        }
        String text = candidate.content() == null || candidate.content().parts() == null ? ""
                : candidate.content().parts().stream()
                .filter(part -> !Boolean.TRUE.equals(part.thought()))
                .map(Part::text)
                .filter(Objects::nonNull)
                .collect(Collectors.joining());
        if (text.isBlank()) {
            throw new AppException(RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        }
        return text;
    }

    // RECITATION, OTHER, MAX_TOKENS and unknown reasons are not the customer's fault, so they are refundable.
    private static RecipeVideoExtractionErrorCode noAnswerCode(String reason) {
        return CONTENT_REFUSALS.contains(reason)
                ? RecipeVideoExtractionErrorCode.AI_REFUSED
                : RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE;
    }

    private void deleteQuietly(String fileName) {
        try {
            HttpRequest delete = baseRequest(URI.create(BASE_URL + "/v1beta/" + fileName), Duration.ofSeconds(15))
                    .DELETE()
                    .build();
            HttpResponse<String> response = httpClient.send(delete, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                log.warn("Could not delete Gemini file {}: HTTP {}", fileName, response.statusCode());
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException exception) {
            log.warn("Could not delete Gemini file {}: {}", fileName, exception.getMessage());
        }
    }

    private HttpRequest.Builder baseRequest(URI uri, Duration timeout) {
        return HttpRequest.newBuilder()
                .uri(uri)
                .timeout(timeout)
                .header("x-goog-api-key", properties.getApiKey());
    }

    private void ensureSuccess(HttpResponse<String> response, String operation) {
        int status = response.statusCode();
        if (status >= 200 && status < 300) {
            return;
        }
        log.warn("Gemini {} failed: HTTP {}, body={}", operation, status, truncate(response.body()));
        if (status == 429 || status >= 500) {
            throw new RetryableStatusException(status);
        }
        throw new AppException(RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
    }

    static final class RetryableStatusException extends RuntimeException {
        final int status;

        RetryableStatusException(int status) {
            super("Gemini returned HTTP " + status, null, false, false);
            this.status = status;
        }
    }

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() <= 500 ? body : body.substring(0, 500) + "...";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FileEnvelope(GeminiFile file) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeminiFile(String name, String uri, String mimeType, String state, VideoMetadata videoMetadata) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record VideoMetadata(String videoDuration) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GenerateResponse(List<Candidate> candidates, PromptFeedback promptFeedback) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Candidate(Content content, String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Content(List<Part> parts) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Part(String text, Boolean thought) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PromptFeedback(String blockReason) {
    }
}
