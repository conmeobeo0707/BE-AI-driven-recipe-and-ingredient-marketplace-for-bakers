package com.manhnv.capstonebakerai.videoextraction.client;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import software.amazon.awssdk.core.exception.SdkClientException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class GeminiVideoClientUnitTest {

    private static final String FILE = "{\"file\":{\"name\":\"files/f1\",\"uri\":\"https://gen/files/f1\",\"mimeType\":\"video/mp4\",\"state\":\"%s\"%s}}";
    private static final String RECIPE_TEXT = "{\\\"isBakingRecipe\\\":true,\\\"title\\\":\\\"Bánh flan\\\"}";

    private final RecipeVideoExtractionProperties properties = new RecipeVideoExtractionProperties();
    private final HttpClient httpClient = mock(HttpClient.class);
    private GeminiVideoClient client;
    private final List<HttpRequest> requests = new ArrayList<>();
    private String uploadState = "ACTIVE";
    private int uploadStartStatus = 200;
    private String videoMetadata = "";
    private BooleanSupplier stillWanted = () -> true;
    private final Map<String, List<Object>> generateReplies = new HashMap<>();
    private boolean readUploadBody = true;
    private boolean dropUploadCause;
    private IOException uploadFailure;
    private byte[] uploadedBody;

    @BeforeEach
    void setUp() throws Exception {
        properties.setEnabled(true);
        properties.setApiKey("gemini-key");
        properties.setModel("m1");
        properties.setFallbackModels(List.of("m2"));
        properties.setMaxAttemptsPerModel(2);
        properties.setRetryBackoff(Duration.ZERO);
        client = new org.objenesis.ObjenesisStd().newInstance(GeminiVideoClient.class);
        ReflectionTestUtils.setField(client, "properties", properties);
        ReflectionTestUtils.setField(client, "objectMapper", JsonMapper.builder().build());
        ReflectionTestUtils.setField(client, "httpClient", httpClient);
        when(httpClient.send(any(HttpRequest.class), any())).thenAnswer(inv -> route(inv.getArgument(0)));
    }

    private static HttpResponse<String> response(int status, String body, Map<String, List<String>> headers) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(response.headers()).thenReturn(HttpHeaders.of(headers, (a, b) -> true));
        return response;
    }

    private static String generateBody(String text, String finishReason) {
        return "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}]},\"finishReason\":\"" + finishReason + "\"}]}";
    }

    private HttpResponse<String> route(HttpRequest request) throws IOException {
        requests.add(request);
        String uri = request.uri().toString();
        if (uri.endsWith("/upload/v1beta/files")) {
            return response(uploadStartStatus, "{}", Map.of("x-goog-upload-url", List.of("https://upload.example/u1")));
        }
        if (uri.equals("https://upload.example/u1")) {
            if (readUploadBody) {
                try {
                    uploadedBody = drain(request.bodyPublisher().orElseThrow());
                } catch (IOException exception) {
                    throw dropUploadCause ? new IOException("Broken pipe") : exception;
                }
            }
            if (uploadFailure != null) {
                throw uploadFailure;
            }
            return response(200, String.format(FILE, uploadState, videoMetadata), Map.of());
        }
        if (request.method().equals("DELETE")) {
            return response(200, "{}", Map.of());
        }
        if (uri.contains(":generateContent")) {
            String model = uri.substring(uri.indexOf("/models/") + 8, uri.indexOf(":generateContent"));
            List<Object> replies = generateReplies.getOrDefault(model, List.of(200));
            Object reply = replies.size() == 1 ? replies.get(0) : replies.remove(0);
            if (reply instanceof IOException io) throw io;
            if (reply instanceof Integer status) {
                return response(status, status == 200 ? generateBody(RECIPE_TEXT, "STOP") : "{\"error\":{}}", Map.of());
            }
            return response(200, (String) reply, Map.of());
        }
        if (uri.contains("/v1beta/files/")) {
            return response(200, String.format(FILE, uploadState, videoMetadata).replace("{\"file\":", "").replaceAll("}$", ""), Map.of());
        }
        throw new IllegalStateException("Unexpected request " + uri);
    }

    private boolean deletedUploadedFile() {
        return requests.stream().anyMatch(r -> r.method().equals("DELETE") && r.uri().toString().endsWith("/v1beta/files/f1"));
    }

    // Reads the request body the way HttpClient does; a failing body surfaces as an IOException with the cause inside.
    private static byte[] drain(HttpRequest.BodyPublisher publisher) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CompletableFuture<Void> done = new CompletableFuture<>();
        publisher.subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] chunk = new byte[item.remaining()];
                item.get(chunk);
                out.writeBytes(chunk);
            }

            @Override
            public void onError(Throwable throwable) {
                done.completeExceptionally(throwable);
            }

            @Override
            public void onComplete() {
                done.complete(null);
            }
        });
        try {
            done.get(5, TimeUnit.SECONDS);
        } catch (ExecutionException exception) {
            throw new IOException("Request body failed", exception.getCause());
        } catch (Exception exception) {
            throw new IOException(exception);
        }
        return out.toByteArray();
    }

    private static R2SourceStream video(byte[] content) {
        return new R2SourceStream(new ByteArrayInputStream(content), content.length);
    }

    private RawExtractedRecipe extract() {
        return client.extractRecipe(video(new byte[]{1, 2, 3}), "video/mp4", "prompt", stillWanted);
    }

    private HttpRequest uploadRequest() {
        return requests.stream().filter(r -> r.uri().toString().equals("https://upload.example/u1")).findFirst().orElseThrow();
    }

    @Test
    void extractRecipeWithGemini_r2Stream_shouldUploadWithContentLength() {
        extract();
        HttpRequest start = requests.stream().filter(r -> r.uri().toString().endsWith("/upload/v1beta/files")).findFirst().orElseThrow();
        assertThat(start.headers().firstValue("X-Goog-Upload-Header-Content-Length")).contains("3");
        assertThat(uploadRequest().bodyPublisher().orElseThrow().contentLength()).isEqualTo(3);
        assertThat(uploadedBody).containsExactly(1, 2, 3);
    }

    @Test
    void extractRecipeWithGemini_r2ReadFails_shouldThrowVideoNotReadable() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Connection reset by R2");
            }
        };
        assertCode(() -> client.extractRecipe(new R2SourceStream(broken, 3), "video/mp4", "prompt", () -> true),
                RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        assertThat(deletedUploadedFile()).isFalse();
    }

    @Test
    void extractRecipeWithGemini_r2ReadFailsAndHttpClientDropsCause_shouldThrowVideoNotReadable() {
        dropUploadCause = true;
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Connection reset by R2");
            }
        };
        assertCode(() -> client.extractRecipe(new R2SourceStream(broken, 3), "video/mp4", "prompt", () -> true),
                RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
    }

    @Test
    void extractRecipeWithGemini_r2SdkErrorWhileReading_shouldThrowVideoNotReadable() {
        InputStream broken = new InputStream() {
            @Override
            public int read() {
                throw SdkClientException.create("checksum mismatch");
            }
        };
        assertCode(() -> client.extractRecipe(new R2SourceStream(broken, 3), "video/mp4", "prompt", () -> true),
                RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
    }

    @Test
    void extractRecipeWithGemini_r2EndsEarly_shouldThrowVideoNotReadable() {
        R2SourceStream shortStream = new R2SourceStream(new ByteArrayInputStream(new byte[]{1, 2, 3}), 10);
        assertCode(() -> client.extractRecipe(shortStream, "video/mp4", "prompt", () -> true),
                RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
    }

    @Test
    void extractRecipeWithGemini_uploadEndsBeforeAllBytesRead_shouldThrowVideoNotReadable() {
        readUploadBody = false;
        assertCode(this::extract, RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        assertThat(deletedUploadedFile()).isTrue();
        assertThat(requests).noneMatch(r -> r.uri().toString().contains(":generateContent"));
    }

    @Test
    void extractRecipeWithGemini_geminiDropsUpload_shouldThrowAiUnavailable() {
        readUploadBody = false;
        uploadFailure = new IOException("Connection reset by Gemini");
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private void generate(String model, Object... replies) {
        generateReplies.put(model, new ArrayList<>(List.of(replies)));
    }

    // UTCID01
    @Test
    void extractRecipeWithGemini_validReply_shouldReturnRecipeAndDeleteUpload() {
        RawExtractedRecipe result = extract();
        assertThat(result.isBakingRecipe()).isTrue();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID02
    @Test
    void extractRecipeWithGemini_firstModelNotFound_shouldUseFallbackModel() {
        generate("m1", 404);
        RawExtractedRecipe result = extract();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(requests).anyMatch(r -> r.uri().toString().contains("/models/m2:generateContent"));
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID03
    @Test
    void extractRecipeWithGemini_quotaExceededOnEveryModel_shouldThrowQuotaExceeded() {
        generate("m1", 429);
        generate("m2", 429);
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_QUOTA_EXCEEDED);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID04
    @Test
    void extractRecipeWithGemini_unavailableOnEveryModel_shouldRetryThenThrowAiUnavailable() {
        generate("m1", 503);
        generate("m2", 503);
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        assertThat(requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).count()).isEqualTo(4);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID05
    @Test
    void extractRecipeWithGemini_uploadStartRejected_shouldThrowAiUnavailable() {
        uploadStartStatus = 400;
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        assertThat(deletedUploadedFile()).isFalse();
    }

    // UTCID06
    @Test
    void extractRecipeWithGemini_timeoutOnEveryModel_shouldThrowAiTimeout() {
        generate("m1", new HttpTimeoutException("timed out"));
        generate("m2", new HttpTimeoutException("timed out"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        assertThat(requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).count()).isEqualTo(2);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID13
    @Test
    void extractRecipeWithGemini_timeoutOnFirstModel_shouldUseFallbackModel() {
        generate("m1", new HttpTimeoutException("timed out"));
        RawExtractedRecipe result = extract();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(requests.stream().filter(r -> r.uri().toString().contains("/models/m1:generateContent")).count()).isEqualTo(1);
        assertThat(requests).anyMatch(r -> r.uri().toString().contains("/models/m2:generateContent"));
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID07
    @Test
    void extractRecipeWithGemini_uploadProcessingFailed_shouldThrowVideoNotReadable() {
        uploadState = "FAILED";
        assertCode(this::extract, RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID08
    @Test
    void extractRecipeWithGemini_uploadStillProcessingAfterTimeout_shouldThrowAiTimeout() {
        uploadState = "PROCESSING";
        properties.setProcessingTimeout(Duration.ofSeconds(-1));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID09
    @Test
    void extractRecipeWithGemini_promptBlocked_shouldThrowAiRefused() {
        generate("m1", "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_REFUSED);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID10
    @Test
    void extractRecipeWithGemini_replyCutAtMaxTokens_shouldThrowInvalidResponse() {
        generate("m1", generateBody("{\\\"isBakingRecipe\\\":tr", "MAX_TOKENS"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        assertThat(deletedUploadedFile()).isTrue();
    }

    // UTCID11
    @Test
    void extractRecipeWithGemini_recitationFinish_shouldThrowRefundableInvalidResponse() {
        generate("m1", generateBody("", "RECITATION"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void extractRecipeWithGemini_otherFinish_shouldThrowRefundableInvalidResponse() {
        generate("m1", generateBody("", "OTHER"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
    }

    @Test
    void extractRecipeWithGemini_safetyFinish_shouldThrowAiRefused() {
        generate("m1", generateBody("", "SAFETY"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_REFUSED);
    }

    @Test
    void extractRecipeWithGemini_promptBlockedForOtherReason_shouldThrowRefundableInvalidResponse() {
        generate("m1", "{\"promptFeedback\":{\"blockReason\":\"OTHER\"}}");
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
    }

    // UTCID12
    @Test
    void extractRecipeWithGemini_replyNotJson_shouldThrowInvalidResponse() {
        generate("m1", generateBody("not json", "STOP"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        assertThat(deletedUploadedFile()).isTrue();
    }

    private HttpRequest firstGenerateRequest() {
        return requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).findFirst().orElseThrow();
    }

    @Test
    void extractRecipeWithGemini_request_shouldAskForConfiguredMaxOutputTokens() throws IOException {
        extract();
        String payload = new String(drain(firstGenerateRequest().bodyPublisher().orElseThrow()),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(properties.getMaxOutputTokens()).isEqualTo(65536);
        assertThat(payload).contains("\"maxOutputTokens\":65536");
    }

    @Test
    void extractRecipeWithGemini_http400OnFirstModel_shouldSwitchToFallbackWithoutRetry() {
        generate("m1", 400);
        RawExtractedRecipe result = extract();
        assertThat(result.title()).isEqualTo("Bánh flan");
        // 400 is not retried on the same model.
        assertThat(requests.stream().filter(r -> r.uri().toString().contains("/models/m1:generateContent")).count())
                .isEqualTo(1);
        assertThat(requests).anyMatch(r -> r.uri().toString().contains("/models/m2:generateContent"));
    }

    @Test
    void extractRecipeWithGemini_http400OnEveryModel_shouldThrowAiUnavailable() {
        generate("m1", 400);
        generate("m2", 400);
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        assertThat(requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).count()).isEqualTo(2);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> objectAt(Map<String, Object> schema, String... path) {
        Map<String, Object> current = schema;
        for (String name : path) {
            Map<String, Object> property = (Map<String, Object>) ((Map<String, Object>) current.get("properties")).get(name);
            current = "ARRAY".equals(property.get("type")) ? (Map<String, Object>) property.get("items") : property;
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static void assertHasRequired(Map<String, Object> object, String... fields) {
        Map<String, Object> properties = (Map<String, Object>) object.get("properties");
        assertThat(properties).containsKeys(fields);
        assertThat((List<String>) object.get("required")).containsExactlyElementsOf(properties.keySet());
        for (String field : fields) {
            if (field.endsWith("Source") && !field.equals("instructionSource")) {
                assertThat((List<String>) ((Map<String, Object>) properties.get(field)).get("enum"))
                        .containsExactly("STATED", "ESTIMATED");
            }
        }
    }

    @Test
    void responseSchema_always_shouldRequireEverySourceAndEvidenceField() {
        Map<String, Object> schema = RecipeExtractionPrompt.responseSchema();
        assertHasRequired(schema, "hasPicture", "hasSpeech", "isBakingRecipe", "servingsSource", "servingsEvidence");
        assertHasRequired(objectAt(schema, "ingredients"), "quantitySource", "quantityEvidence");
        assertHasRequired(objectAt(schema, "steps"), "instructionSource", "durationSource", "durationEvidence");
        assertHasRequired(objectAt(schema, "steps", "instructionSource"), "channels", "from", "to");
        assertHasRequired(objectAt(schema, "steps", "ingredients"), "unit", "quantitySource", "quantityEvidence");
        assertHasRequired(objectAt(schema, "steps", "ingredients", "quantityEvidence"), "channel", "at", "text");
    }

    @Test
    void extractRecipeWithGemini_replyWithSourceFields_shouldParseThem() {
        String json = """
                {"isBakingRecipe":true,"servings":4,"servingsSource":"STATED",
                 "servingsEvidence":[{"channel":"SPEECH","at":"00:05","text":"cho 4 người"}],
                 "steps":[{"instruction":"Hấp","instructionSource":{"channels":["SPEECH","VISUAL"],"from":"05:55","to":"07:44"},
                 "ingredients":[{"key":"i1","quantity":100,"unit":"g","quantitySource":"STATED","quantityEvidence":[]}]}]}
                """.replace("\n", "").replace("\"", "\\\"");
        generate("m1", generateBody(json, "STOP"));

        RawExtractedRecipe result = extract();

        assertThat(result.servingsEvidence())
                .containsExactly(new RawExtractedRecipe.Evidence("SPEECH", "00:05", "cho 4 người"));
        assertThat(result.steps().getFirst().instructionSource())
                .isEqualTo(new RawExtractedRecipe.InstructionSource(List.of("SPEECH", "VISUAL"), "05:55", "07:44"));
        assertThat(result.steps().getFirst().ingredients().getFirst().unit()).isEqualTo("g");
    }

    private void givenDuration(String duration) {
        videoMetadata = ",\"videoMetadata\":{\"videoDuration\":\"" + duration + "\"}";
    }

    private long modelCalls() {
        return requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).count();
    }

    @ParameterizedTest
    // The last two have no usable duration, which must not block the customer.
    @ValueSource(strings = {"300s", "600s", "600.4s", "unknown", ""})
    void extractRecipeWithGemini_videoWithinLimitOrUnknownDuration_shouldBeAnalyzed(String duration) {
        givenDuration(duration);
        assertThat(extract().title()).isEqualTo("Bánh flan");
    }

    @ParameterizedTest
    @ValueSource(strings = {"601s", "1620.250s"})
    void extractRecipeWithGemini_videoOver10Minutes_shouldStopBeforeAnyModelCall(String duration) {
        givenDuration(duration);
        assertCode(this::extract, RecipeVideoExtractionErrorCode.VIDEO_TOO_LONG);
        assertThat(modelCalls()).isZero();
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void extractRecipeWithGemini_noLongerWantedAfterFirstCall_shouldNotCallAgainAndDeleteUpload() {
        generate("m1", 503);
        stillWanted = () -> modelCalls() == 0;
        assertThatThrownBy(this::extract).isInstanceOf(ExtractionCancelledException.class);
        assertThat(modelCalls()).isEqualTo(1);
        assertThat(deletedUploadedFile()).isTrue();
    }
}
