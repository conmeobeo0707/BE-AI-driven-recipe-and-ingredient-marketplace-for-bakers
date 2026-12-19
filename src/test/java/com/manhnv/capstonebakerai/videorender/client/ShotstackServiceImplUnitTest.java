package com.manhnv.capstonebakerai.videorender.client;

import com.manhnv.capstonebakerai.videorender.dto.request.ShotstackWebhookRequest;
import com.manhnv.capstonebakerai.videorender.event.ShotstackRenderVerifiedEvent;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.net.SocketTimeoutException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ShotstackServiceImplUnitTest {

    private static final String BASE = "https://api.shotstack.io/stage";
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private MockRestServiceServer server;
    private MockRestServiceServer downloadServer;
    private ShotstackServiceImpl service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        service = new ShotstackServiceImpl(builder.build(), publisher);
        RestClient.Builder downloadBuilder = RestClient.builder();
        downloadServer = MockRestServiceServer.bindTo(downloadBuilder).build();
        ReflectionTestUtils.setField(service, "downloadClient", downloadBuilder.build());
        ReflectionTestUtils.setField(service, "apiKey", "key-123");
        ReflectionTestUtils.setField(service, "callbackUrl", "https://api.example.com/api/v1/media/videos/webhook");
    }

    private static void assertStatus(ThrowingCallable call, HttpStatus status, String reason) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class).satisfies(e -> {
            assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(status.value());
            assertThat(((ResponseStatusException) e).getReason()).isEqualTo(reason);
        });
    }

    private void expectRender(String body) {
        server.expect(requestTo(BASE + "/render")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    // UTCID01
    @Test
    void createShotstackRender_validEdit_shouldSendCallbackAndReturnRenderId() {
        server.expect(requestTo(BASE + "/render")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.callback").value("https://api.example.com/api/v1/media/videos/webhook"))
                .andExpect(jsonPath("$.timeline").exists())
                .andRespond(withSuccess("{\"response\":{\"id\":\"r-1\"}}", MediaType.APPLICATION_JSON));
        assertThat(service.createRender(Map.of("timeline", Map.of("tracks", "x")))).isEqualTo("r-1");
        server.verify();
    }

    // UTCID02
    @Test
    void createShotstackRender_noCallbackUrl_shouldSendWithoutCallback() {
        ReflectionTestUtils.setField(service, "callbackUrl", "");
        server.expect(requestTo(BASE + "/render")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.callback").doesNotExist())
                .andRespond(withSuccess("{\"response\":{\"id\":\"r-1\"}}", MediaType.APPLICATION_JSON));
        assertThat(service.createRender(Map.of("timeline", Map.of()))).isEqualTo("r-1");
        server.verify();
    }

    // UTCID03
    @Test
    void createShotstackRender_blankApiKey_shouldThrowServiceUnavailable() {
        ReflectionTestUtils.setField(service, "apiKey", " ");
        assertStatus(() -> service.createRender(Map.of()), HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured");
        server.verify();
    }

    // UTCID04
    @Test
    void createShotstackRender_providerRejectsEdit_shouldThrowBadGateway() {
        server.expect(requestTo(BASE + "/render")).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .body("{\"message\":\"Invalid edit\"}").contentType(MediaType.APPLICATION_JSON));
        assertStatus(() -> service.createRender(Map.of("timeline", Map.of())), HttpStatus.BAD_GATEWAY, "Shotstack render request failed");
    }

    // UTCID05
    @Test
    void createShotstackRender_requestTimesOut_shouldThrowBadGateway() {
        server.expect(requestTo(BASE + "/render")).andRespond(withException(new SocketTimeoutException("timeout")));
        assertStatus(() -> service.createRender(Map.of("timeline", Map.of())), HttpStatus.BAD_GATEWAY, "Shotstack render request failed");
    }

    // UTCID06
    @Test
    void createShotstackRender_noRenderIdInReply_shouldThrowBadGateway() {
        expectRender("{\"success\":true}");
        assertStatus(() -> service.createRender(Map.of("timeline", Map.of())), HttpStatus.BAD_GATEWAY, "Shotstack did not return a render ID");
    }

    // UTCID01
    @Test
    void downloadShotstackOutput_httpsUrl_shouldReturnBytes() {
        downloadServer.expect(requestTo("https://cdn.shotstack.io/v.mp4"))
                .andRespond(withSuccess(new byte[]{1, 2, 3}, MediaType.APPLICATION_OCTET_STREAM));
        assertThat(service.downloadOutput("https://cdn.shotstack.io/v.mp4")).containsExactly(1, 2, 3);
    }

    // UTCID02
    @Test
    void downloadShotstackOutput_nullUrl_shouldThrowInvalidUrl() {
        assertStatus(() -> service.downloadOutput(null), HttpStatus.BAD_GATEWAY, "Shotstack output URL is invalid");
    }

    // UTCID03
    @Test
    void downloadShotstackOutput_httpUrl_shouldThrowInvalidUrl() {
        assertStatus(() -> service.downloadOutput("http://cdn.shotstack.io/v.mp4"), HttpStatus.BAD_GATEWAY, "Shotstack output URL is invalid");
    }

    // UTCID04
    @Test
    void downloadShotstackOutput_notFound_shouldThrowCouldNotDownload() {
        downloadServer.expect(requestTo("https://cdn.shotstack.io/v.mp4")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertStatus(() -> service.downloadOutput("https://cdn.shotstack.io/v.mp4"), HttpStatus.BAD_GATEWAY, "Could not download Shotstack output");
    }

    // UTCID05
    @Test
    void downloadShotstackOutput_emptyBody_shouldThrowEmptyOutput() {
        downloadServer.expect(requestTo("https://cdn.shotstack.io/v.mp4")).andRespond(withSuccess(new byte[0], MediaType.APPLICATION_OCTET_STREAM));
        assertStatus(() -> service.downloadOutput("https://cdn.shotstack.io/v.mp4"), HttpStatus.BAD_GATEWAY, "Shotstack output is empty");
    }

    private static ShotstackWebhookRequest webhook(String type, String action, String id) {
        ShotstackWebhookRequest request = new ShotstackWebhookRequest();
        ReflectionTestUtils.setField(request, "type", type);
        ReflectionTestUtils.setField(request, "action", action);
        ReflectionTestUtils.setField(request, "id", id);
        return request;
    }

    private void expectStatus(String id, String body) {
        server.expect(requestTo(BASE + "/render/" + id)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private ShotstackRenderVerifiedEvent published() {
        ArgumentCaptor<ShotstackRenderVerifiedEvent> event = ArgumentCaptor.forClass(ShotstackRenderVerifiedEvent.class);
        verify(publisher).publishEvent(event.capture());
        return event.getValue();
    }

    // UTCID01
    @Test
    void handleShotstackWebhook_doneRender_shouldPublishVerifiedResult() {
        expectStatus("r-1", "{\"response\":{\"status\":\"done\",\"url\":\"https://cdn/v.mp4\"}}");
        service.handleWebhook(webhook("edit", "render", "r-1"));
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "done", "https://cdn/v.mp4", null));
    }

    // UTCID02
    @Test
    void handleShotstackWebhook_uppercaseFailedRender_shouldPublishVerifiedFailure() {
        expectStatus("r-1", "{\"response\":{\"status\":\"failed\",\"error\":\"Out of credits\"}}");
        service.handleWebhook(webhook("EDIT", "RENDER", "r-1"));
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "failed", null, "Out of credits"));
    }

    // UTCID03
    @Test
    void handleShotstackWebhook_nonRenderAction_shouldBeIgnored() {
        service.handleWebhook(webhook("edit", "poster", "r-1"));
        verify(publisher, never()).publishEvent(any());
        server.verify();
    }

    // UTCID04
    @Test
    void handleShotstackWebhook_missingType_shouldBeIgnored() {
        service.handleWebhook(webhook(null, "render", "r-1"));
        verify(publisher, never()).publishEvent(any());
        server.verify();
    }

    // UTCID05
    @Test
    void handleShotstackWebhook_blankRenderId_shouldThrowBadRequest() {
        assertStatus(() -> service.handleWebhook(webhook("edit", "render", "")), HttpStatus.BAD_REQUEST, "Invalid Shotstack render webhook");
        verify(publisher, never()).publishEvent(any());
    }

    // UTCID06
    @Test
    void handleShotstackWebhook_statusCheckFails_shouldThrowBadGateway() {
        server.expect(requestTo(BASE + "/render/r-1")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        assertStatus(() -> service.handleWebhook(webhook("edit", "render", "r-1")), HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook");
        verify(publisher, never()).publishEvent(any());
    }

    // UTCID07
    @Test
    void handleShotstackWebhook_incompleteStatus_shouldThrowBadGateway() {
        expectStatus("r-1", "{\"response\":{}}");
        assertStatus(() -> service.handleWebhook(webhook("edit", "render", "r-1")), HttpStatus.BAD_GATEWAY, "Shotstack status response is incomplete");
        verify(publisher, never()).publishEvent(any());
    }

    // UTCID01
    @Test
    void pollShotstackRender_doneRender_shouldPublishResult() {
        expectStatus("r-1", "{\"response\":{\"status\":\"done\",\"url\":\"https://cdn/v.mp4\"}}");
        service.pollAndPublish("r-1");
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "done", "https://cdn/v.mp4", null));
    }

    // UTCID02
    @Test
    void pollShotstackRender_failedRender_shouldPublishFailure() {
        expectStatus("r-1", "{\"response\":{\"status\":\"failed\",\"error\":\"Bad asset\"}}");
        service.pollAndPublish("r-1");
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "failed", null, "Bad asset"));
    }

    // UTCID03
    @Test
    void pollShotstackRender_stillRendering_shouldPublishProgress() {
        expectStatus("r-1", "{\"response\":{\"status\":\"rendering\"}}");
        service.pollAndPublish("r-1");
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "rendering", null, null));
    }

    // UTCID04
    @Test
    void pollShotstackRender_requestTimesOut_shouldThrowBadGateway() {
        server.expect(requestTo(BASE + "/render/r-1")).andRespond(withException(new SocketTimeoutException("timeout")));
        assertStatus(() -> service.pollAndPublish("r-1"), HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook");
        verify(publisher, never()).publishEvent(any());
    }

    // UTCID05
    @Test
    void pollShotstackRender_blankStatus_shouldThrowBadGateway() {
        expectStatus("r-1", "{\"response\":{\"status\":\"\"}}");
        assertStatus(() -> service.pollAndPublish("r-1"), HttpStatus.BAD_GATEWAY, "Shotstack status response is incomplete");
        verify(publisher, never()).publishEvent(any());
    }

    // UTCID01
    @Test
    void generateShotstackAsset_queuedGeneration_shouldSendIdempotencyKeyAndReturnPending() {
        server.expect(requestTo(BASE + "/generate")).andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("Idempotency-Key", "clip-1"))
                .andExpect(jsonPath("$.asset.type").value("video"))
                .andExpect(jsonPath("$.length").value(5))
                .andRespond(withStatus(HttpStatus.ACCEPTED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"g-1\",\"status\":\"queued\"}"));
        GeneratedAsset asset = service.generate(Map.of("asset", Map.of("type", "video", "prompt", "p"), "length", 5), "clip-1");
        assertThat(asset.id()).isEqualTo("g-1");
        assertThat(asset.done()).isFalse();
        server.verify();
    }

    // UTCID01
    @Test
    void quote_request_shouldReturnCredits() {
        server.expect(requestTo(BASE + "/generate/quote")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"credits\":0.6945,\"ceiling\":false}", MediaType.APPLICATION_JSON));
        assertThat(service.quote(Map.of("asset", Map.of()))).isEqualTo(0.6945);
    }

    // UTCID06
    @Test
    void pollShotstackRender_done_shouldReportBilledSecondsAndFreeSandbox() {
        expectStatus("r-1", "{\"response\":{\"status\":\"done\",\"url\":\"u\",\"plan\":\"basic\",\"billable\":6.77}}");
        service.pollAndPublish("r-1");
        verify(publisher).publishEvent(new ShotstackRenderVerifiedEvent("r-1", "done", "u", null, 6.77));
    }

    // UTCID07
    @Test
    void pollShotstackRender_sandbox_shouldBeFree() {
        expectStatus("r-1", "{\"response\":{\"status\":\"done\",\"url\":\"u\",\"plan\":\"sandbox\",\"billable\":6.77}}");
        service.pollAndPublish("r-1");
        verify(publisher).publishEvent(new ShotstackRenderVerifiedEvent("r-1", "done", "u", null, 0.0));
    }

    // UTCID01
    @Test
    void mediaSeconds_probedFile_shouldEncodeUrlAndReadDuration() {
        server.expect(requestTo(BASE + "/probe/https%3A%2F%2Fcdn.shotstack.io%2Fa%2Fv.mp3")).andRespond(withSuccess(
                "{\"success\":true,\"response\":{\"metadata\":{\"streams\":[],\"format\":{\"duration\":\"6.269375\"}}}}",
                MediaType.APPLICATION_JSON));
        assertThat(service.mediaSeconds("https://cdn.shotstack.io/a/v.mp3")).isEqualTo(6.269375);
    }

    // UTCID02
    @Test
    void generateShotstackAsset_doneAtOnce_shouldReturnUrl() {
        server.expect(requestTo(BASE + "/generate")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"success\":true,\"response\":{\"id\":\"g-2\",\"status\":\"done\",\"url\":\"https://cdn.shotstack.io/g.mp4\"}}",
                        MediaType.APPLICATION_JSON));
        GeneratedAsset asset = service.generate(Map.of("asset", Map.of()), "k");
        assertThat(asset.done()).isTrue();
        assertThat(asset.url()).isEqualTo("https://cdn.shotstack.io/g.mp4");
    }

    // UTCID03
    @Test
    void generateShotstackAsset_noCredits_shouldTellWhatIsLeft() {
        server.expect(requestTo(BASE + "/generate")).andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"Insufficient generation credits.\",\"available\":1.04}"));
        assertThatThrownBy(() -> service.generate(Map.of(), "k")).isInstanceOf(InsufficientCreditsException.class)
                .satisfies(e -> assertThat(((InsufficientCreditsException) e).getAvailable()).isEqualTo(1.04));
    }

    // UTCID04
    @Test
    void generateShotstackAsset_blankApiKey_shouldThrowServiceUnavailable() {
        ReflectionTestUtils.setField(service, "apiKey", "");
        assertStatus(() -> service.generate(Map.of(), "k"), HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured");
    }

    // UTCID01
    @Test
    void getShotstackGeneration_failedGeneration_shouldReturnError() {
        server.expect(requestTo(BASE + "/generate/g-9")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"data\":{\"id\":\"g-9\",\"attributes\":{\"status\":\"failed\",\"error\":\"nsfw\"}}}",
                        MediaType.APPLICATION_JSON));
        GeneratedAsset asset = service.getGeneration("g-9");
        assertThat(asset.failed()).isTrue();
        assertThat(asset.error()).isEqualTo("nsfw");
        assertThat(asset.id()).isEqualTo("g-9");
    }
}
