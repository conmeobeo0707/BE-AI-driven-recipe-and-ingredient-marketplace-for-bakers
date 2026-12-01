package com.manhnv.capstonebakerai.videoextraction.client;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import com.manhnv.capstonebakerai.videoextraction.exception.RecipeVideoExtractionErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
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

    private static final String FILE = "{\"file\":{\"name\":\"files/f1\",\"uri\":\"https://gen/files/f1\",\"mimeType\":\"video/mp4\",\"state\":\"%s\"}}";
    private static final String RECIPE_TEXT = "{\\\"isRecipe\\\":true,\\\"title\\\":\\\"Bánh flan\\\"}";

    private final RecipeVideoExtractionProperties properties = new RecipeVideoExtractionProperties();
    private final HttpClient httpClient = mock(HttpClient.class);
    private GeminiVideoClient client;
    private final List<HttpRequest> requests = new ArrayList<>();
    private String uploadState = "ACTIVE";
    private int uploadStartStatus = 200;
    private final Map<String, List<Object>> generateReplies = new HashMap<>();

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
            return response(200, String.format(FILE, uploadState), Map.of());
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
            return response(200, String.format(FILE, uploadState).replace("{\"file\":", "").replaceAll("}$", ""), Map.of());
        }
        throw new IllegalStateException("Unexpected request " + uri);
    }

    private boolean deletedUploadedFile() {
        return requests.stream().anyMatch(r -> r.method().equals("DELETE") && r.uri().toString().endsWith("/v1beta/files/f1"));
    }

    private RawExtractedRecipe extract() {
        return client.extractRecipe(new byte[]{1, 2, 3}, "video/mp4", "prompt");
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private void generate(String model, Object... replies) {
        generateReplies.put(model, new ArrayList<>(List.of(replies)));
    }

    @Test
    void ExtractRecipeWithGemini_UTCID01() {
        RawExtractedRecipe result = extract();
        assertThat(result.isRecipe()).isTrue();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID02() {
        generate("m1", 404);
        RawExtractedRecipe result = extract();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(requests).anyMatch(r -> r.uri().toString().contains("/models/m2:generateContent"));
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID03() {
        generate("m1", 429);
        generate("m2", 429);
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_QUOTA_EXCEEDED);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID04() {
        generate("m1", 503);
        generate("m2", 503);
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        assertThat(requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).count()).isEqualTo(4);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID05() {
        uploadStartStatus = 400;
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_UNAVAILABLE);
        assertThat(deletedUploadedFile()).isFalse();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID06() {
        generate("m1", new HttpTimeoutException("timed out"));
        generate("m2", new HttpTimeoutException("timed out"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        assertThat(requests.stream().filter(r -> r.uri().toString().contains(":generateContent")).count()).isEqualTo(2);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID13() {
        generate("m1", new HttpTimeoutException("timed out"));
        RawExtractedRecipe result = extract();
        assertThat(result.title()).isEqualTo("Bánh flan");
        assertThat(requests.stream().filter(r -> r.uri().toString().contains("/models/m1:generateContent")).count()).isEqualTo(1);
        assertThat(requests).anyMatch(r -> r.uri().toString().contains("/models/m2:generateContent"));
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID07() {
        uploadState = "FAILED";
        assertCode(this::extract, RecipeVideoExtractionErrorCode.VIDEO_NOT_READABLE);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID08() {
        uploadState = "PROCESSING";
        properties.setProcessingTimeout(Duration.ofSeconds(-1));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_TIMEOUT);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID09() {
        generate("m1", "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}");
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_REFUSED);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID10() {
        generate("m1", generateBody("{\\\"isRecipe\\\":tr", "MAX_TOKENS"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID11() {
        generate("m1", generateBody("", "RECITATION"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_REFUSED);
        assertThat(deletedUploadedFile()).isTrue();
    }

    @Test
    void ExtractRecipeWithGemini_UTCID12() {
        generate("m1", generateBody("not json", "STOP"));
        assertCode(this::extract, RecipeVideoExtractionErrorCode.AI_INVALID_RESPONSE);
        assertThat(deletedUploadedFile()).isTrue();
    }
}
