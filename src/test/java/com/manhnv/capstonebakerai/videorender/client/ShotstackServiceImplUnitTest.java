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

    @Test
    void CreateShotstackRender_UTCID01() {
        server.expect(requestTo(BASE + "/render")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.callback").value("https://api.example.com/api/v1/media/videos/webhook"))
                .andExpect(jsonPath("$.timeline").exists())
                .andRespond(withSuccess("{\"response\":{\"id\":\"r-1\"}}", MediaType.APPLICATION_JSON));
        assertThat(service.createRender(Map.of("timeline", Map.of("tracks", "x")))).isEqualTo("r-1");
        server.verify();
    }

    @Test
    void CreateShotstackRender_UTCID02() {
        ReflectionTestUtils.setField(service, "callbackUrl", "");
        server.expect(requestTo(BASE + "/render")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.callback").doesNotExist())
                .andRespond(withSuccess("{\"response\":{\"id\":\"r-1\"}}", MediaType.APPLICATION_JSON));
        assertThat(service.createRender(Map.of("timeline", Map.of()))).isEqualTo("r-1");
        server.verify();
    }

    @Test
    void CreateShotstackRender_UTCID03() {
        ReflectionTestUtils.setField(service, "apiKey", " ");
        assertStatus(() -> service.createRender(Map.of()), HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured");
        server.verify();
    }

    @Test
    void CreateShotstackRender_UTCID04() {
        server.expect(requestTo(BASE + "/render")).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .body("{\"message\":\"Invalid edit\"}").contentType(MediaType.APPLICATION_JSON));
        assertStatus(() -> service.createRender(Map.of("timeline", Map.of())), HttpStatus.BAD_GATEWAY, "Shotstack render request failed");
    }

    @Test
    void CreateShotstackRender_UTCID05() {
        server.expect(requestTo(BASE + "/render")).andRespond(withException(new SocketTimeoutException("timeout")));
        assertStatus(() -> service.createRender(Map.of("timeline", Map.of())), HttpStatus.BAD_GATEWAY, "Shotstack render request failed");
    }

    @Test
    void CreateShotstackRender_UTCID06() {
        expectRender("{\"success\":true}");
        assertStatus(() -> service.createRender(Map.of("timeline", Map.of())), HttpStatus.BAD_GATEWAY, "Shotstack did not return a render ID");
    }

    @Test
    void DownloadShotstackOutput_UTCID01() {
        downloadServer.expect(requestTo("https://cdn.shotstack.io/v.mp4"))
                .andRespond(withSuccess(new byte[]{1, 2, 3}, MediaType.APPLICATION_OCTET_STREAM));
        assertThat(service.downloadOutput("https://cdn.shotstack.io/v.mp4")).containsExactly(1, 2, 3);
    }

    @Test
    void DownloadShotstackOutput_UTCID02() {
        assertStatus(() -> service.downloadOutput(null), HttpStatus.BAD_GATEWAY, "Shotstack output URL is invalid");
    }

    @Test
    void DownloadShotstackOutput_UTCID03() {
        assertStatus(() -> service.downloadOutput("http://cdn.shotstack.io/v.mp4"), HttpStatus.BAD_GATEWAY, "Shotstack output URL is invalid");
    }

    @Test
    void DownloadShotstackOutput_UTCID04() {
        downloadServer.expect(requestTo("https://cdn.shotstack.io/v.mp4")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertStatus(() -> service.downloadOutput("https://cdn.shotstack.io/v.mp4"), HttpStatus.BAD_GATEWAY, "Could not download Shotstack output");
    }

    @Test
    void DownloadShotstackOutput_UTCID05() {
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

    @Test
    void HandleShotstackWebhook_UTCID01() {
        expectStatus("r-1", "{\"response\":{\"status\":\"done\",\"url\":\"https://cdn/v.mp4\"}}");
        service.handleWebhook(webhook("edit", "render", "r-1"));
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "done", "https://cdn/v.mp4", null));
    }

    @Test
    void HandleShotstackWebhook_UTCID02() {
        expectStatus("r-1", "{\"response\":{\"status\":\"failed\",\"error\":\"Out of credits\"}}");
        service.handleWebhook(webhook("EDIT", "RENDER", "r-1"));
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "failed", null, "Out of credits"));
    }

    @Test
    void HandleShotstackWebhook_UTCID03() {
        service.handleWebhook(webhook("edit", "poster", "r-1"));
        verify(publisher, never()).publishEvent(any());
        server.verify();
    }

    @Test
    void HandleShotstackWebhook_UTCID04() {
        service.handleWebhook(webhook(null, "render", "r-1"));
        verify(publisher, never()).publishEvent(any());
        server.verify();
    }

    @Test
    void HandleShotstackWebhook_UTCID05() {
        assertStatus(() -> service.handleWebhook(webhook("edit", "render", "")), HttpStatus.BAD_REQUEST, "Invalid Shotstack render webhook");
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void HandleShotstackWebhook_UTCID06() {
        server.expect(requestTo(BASE + "/render/r-1")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        assertStatus(() -> service.handleWebhook(webhook("edit", "render", "r-1")), HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook");
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void HandleShotstackWebhook_UTCID07() {
        expectStatus("r-1", "{\"response\":{}}");
        assertStatus(() -> service.handleWebhook(webhook("edit", "render", "r-1")), HttpStatus.BAD_GATEWAY, "Shotstack status response is incomplete");
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void PollShotstackRender_UTCID01() {
        expectStatus("r-1", "{\"response\":{\"status\":\"done\",\"url\":\"https://cdn/v.mp4\"}}");
        service.pollAndPublish("r-1");
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "done", "https://cdn/v.mp4", null));
    }

    @Test
    void PollShotstackRender_UTCID02() {
        expectStatus("r-1", "{\"response\":{\"status\":\"failed\",\"error\":\"Bad asset\"}}");
        service.pollAndPublish("r-1");
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "failed", null, "Bad asset"));
    }

    @Test
    void PollShotstackRender_UTCID03() {
        expectStatus("r-1", "{\"response\":{\"status\":\"rendering\"}}");
        service.pollAndPublish("r-1");
        assertThat(published()).isEqualTo(new ShotstackRenderVerifiedEvent("r-1", "rendering", null, null));
    }

    @Test
    void PollShotstackRender_UTCID04() {
        server.expect(requestTo(BASE + "/render/r-1")).andRespond(withException(new SocketTimeoutException("timeout")));
        assertStatus(() -> service.pollAndPublish("r-1"), HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook");
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void PollShotstackRender_UTCID05() {
        expectStatus("r-1", "{\"response\":{\"status\":\"\"}}");
        assertStatus(() -> service.pollAndPublish("r-1"), HttpStatus.BAD_GATEWAY, "Shotstack status response is incomplete");
        verify(publisher, never()).publishEvent(any());
    }
}
