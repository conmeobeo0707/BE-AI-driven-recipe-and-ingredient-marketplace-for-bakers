package com.manhnv.capstonebakerai.videorender.client;

import tools.jackson.databind.JsonNode;
import com.manhnv.capstonebakerai.videorender.config.ShotstackConfig;
import com.manhnv.capstonebakerai.videorender.dto.request.ShotstackWebhookRequest;
import com.manhnv.capstonebakerai.videorender.event.ShotstackRenderVerifiedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ShotstackServiceImpl implements ShotstackService {
    private final RestClient shotstackRestClient;
    private final ApplicationEventPublisher eventPublisher;
    private final RestClient downloadClient = RestClient.builder()
            .requestFactory(ShotstackConfig.requestFactory(ShotstackConfig.DOWNLOAD_READ_TIMEOUT))
            .build();

    @Value("${app.shotstack.api-key:}")
    private String apiKey;
    @Value("${app.shotstack.callback-url}")
    private String callbackUrl;

    @Override
    public String createRender(Map<String, Object> edit) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured");
        }
        Map<String, Object> payload = new LinkedHashMap<>(edit);
        if (callbackUrl != null && !callbackUrl.isBlank()) payload.put("callback", callbackUrl);
        JsonNode queued;
        try {
            queued = shotstackRestClient.post().uri("/render")
                    .body(payload).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            // Shotstack's actual rejection reason (invalid API key, quota exceeded, malformed
            // edit, ...) is in its response body — log it, since the client only gets a generic
            // 502 (ApiResponse.error only ever carries getReason(), not the cause).
            log.error("Shotstack /render rejected the request: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack render request failed", e);
        } catch (Exception e) {
            log.error("Shotstack /render call failed", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack render request failed", e);
        }
        String renderId = queued == null ? null : queued.path("response").path("id").asText(null);
        if (renderId == null || renderId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack did not return a render ID");
        }
        return renderId;
    }

    @Override
    public GeneratedAsset generate(Map<String, Object> request, String idempotencyKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured");
        }
        JsonNode body;
        try {
            body = shotstackRestClient.post().uri("/generate")
                    .header("Idempotency-Key", idempotencyKey)
                    .body(request).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            log.error("Shotstack /generate rejected the request: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            if (e.getStatusCode().value() == 402) throw new InsufficientCreditsException(e.getResponseBodyAsString(), e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Shotstack generate request failed: " + e.getStatusCode().value() + " " + e.getResponseBodyAsString(), e);
        } catch (Exception e) {
            log.error("Shotstack /generate call failed", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack generate request failed", e);
        }
        GeneratedAsset asset = parseGeneration(body);
        if (asset.id() == null || asset.id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack did not return a generation ID");
        }
        return asset;
    }

    @Override
    public GeneratedAsset getGeneration(String generationId) {
        JsonNode body;
        try {
            body = shotstackRestClient.get().uri("/generate/{id}", generationId).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not check Shotstack generation", e);
        }
        GeneratedAsset asset = parseGeneration(body);
        return new GeneratedAsset(asset.id() == null ? generationId : asset.id(), asset.status(), asset.url(), asset.error());
    }

    @Override
    public Double quote(Map<String, Object> request) {
        JsonNode body;
        try {
            body = shotstackRestClient.post().uri("/generate/quote").body(request).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not get a Shotstack quote", e);
        }
        return body != null && body.path("credits").isNumber() ? body.path("credits").asDouble() : null;
    }

    @Override
    public double mediaSeconds(String url) {
        JsonNode body;
        try {
            body = shotstackRestClient.get().uri("/probe/{url}", url).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not measure the media file", e);
        }
        if (body == null) return 0;
        // ffprobe output: the duration is a string ("6.269375").
        return body.path("response").path("metadata").path("format").path("duration").asDouble(0);
    }

    /** Reads id/status/url/error from the body itself or from a {@code response}/{@code data}(.attributes) wrapper. */
    static GeneratedAsset parseGeneration(JsonNode body) {
        if (body == null) return new GeneratedAsset(null, "", null, null);
        JsonNode node = body;
        for (String wrapper : new String[]{"response", "data"}) {
            if (body.path(wrapper).isObject()) {
                node = body.path(wrapper);
                break;
            }
        }
        JsonNode attributes = node.path("attributes").isObject() ? node.path("attributes") : node;
        return new GeneratedAsset(text(node, "id", text(attributes, "id", null)),
                text(attributes, "status", ""), text(attributes, "url", null), text(attributes, "error", null));
    }

    private static String text(JsonNode node, String field, String fallback) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) return fallback;
        return value.isValueNode() ? value.asText() : value.toString();
    }

    @Override
    public byte[] downloadOutput(String url) {
        if (url == null || !url.startsWith("https://")) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack output URL is invalid");
        }
        byte[] content;
        try {
            content = downloadClient.get().uri(URI.create(url)).retrieve().body(byte[].class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not download Shotstack output", e);
        }
        if (content == null || content.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack output is empty");
        }
        return content;
    }

    @Override
    public void handleWebhook(ShotstackWebhookRequest webhook) {
        if (!"edit".equalsIgnoreCase(webhook.getType()) || !"render".equalsIgnoreCase(webhook.getAction())) {
            log.debug("Ignoring Shotstack webhook type={} action={} id={}",
                    webhook.getType(), webhook.getAction(), webhook.getId());
            return;
        }
        if (webhook.getId() == null || webhook.getId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Shotstack render webhook");
        }
        // Shotstack webhooks are unsigned: verify with the provider before publishing the result.
        verifyAndPublish(webhook.getId());
    }

    @Override
    public void pollAndPublish(String renderId) {
        verifyAndPublish(renderId);
    }

    private void verifyAndPublish(String renderId) {
        JsonNode authoritative;
        try {
            authoritative = shotstackRestClient.get().uri("/render/{id}", renderId)
                    .retrieve().body(JsonNode.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook", e);
        }
        JsonNode details = authoritative == null ? null : authoritative.path("response");
        String status = details == null ? "" : details.path("status").asText("");
        if (status.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack status response is incomplete");
        }
        // Synchronous delivery keeps callback acknowledgement after the recipe update succeeds.
        eventPublisher.publishEvent(new ShotstackRenderVerifiedEvent(renderId, status,
                details.hasNonNull("url") ? details.path("url").asText() : null,
                details.hasNonNull("error") ? details.path("error").asText() : null, billedSeconds(details)));
    }

    /** Sandbox renders are free. */
    private static Double billedSeconds(JsonNode details) {
        if ("sandbox".equalsIgnoreCase(details.path("plan").asText(""))) return 0.0;
        JsonNode seconds = details.path("billable").isNumber() ? details.path("billable") : details.path("duration");
        return seconds.isNumber() ? seconds.asDouble() : null;
    }
}
