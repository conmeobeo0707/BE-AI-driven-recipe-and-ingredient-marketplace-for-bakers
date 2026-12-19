package com.manhnv.capstonebakerai.videorender.composer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class GroqRetryUnitTest {

    private final HttpClient client = mock(HttpClient.class);
    private final HttpRequest request = HttpRequest.newBuilder(URI.create("https://groq.test")).build();
    private final List<Duration> waits = new ArrayList<>();
    private final List<HttpResponse<String>> answers = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        when(client.send(any(), any(HttpResponse.BodyHandler.class))).thenAnswer(inv -> answers.remove(0));
    }

    private void answer(int status, String retryAfter) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.headers()).thenReturn(HttpHeaders.of(
                retryAfter == null ? Map.of() : Map.of("retry-after", List.of(retryAfter)), (a, b) -> true));
        answers.add(response);
    }

    // UTCID01
    @Test
    void send_rateLimitedThenOk_shouldWaitAsAskedAndAnswer() throws Exception {
        answer(429, "20");
        answer(503, null);
        answer(200, null);
        assertThat(GroqRetry.send(client, request, waits::add).statusCode()).isEqualTo(200);
        assertThat(waits).containsExactly(Duration.ofSeconds(21), Duration.ofSeconds(15));
    }

    // UTCID02
    @Test
    void send_dailyLimitOrBadRequest_shouldGiveUpAtOnce() {
        answer(429, "3600");
        answer(400, null);
        assertThatThrownBy(() -> GroqRetry.send(client, request, waits::add)).hasMessageContaining("429");
        assertThatThrownBy(() -> GroqRetry.send(client, request, waits::add)).hasMessageContaining("400");
        assertThat(waits).isEmpty();
    }

    // UTCID01
    @Test
    void twice_firstCallFails_shouldAskOnceMoreOnly() throws Exception {
        List<String> calls = new ArrayList<>();
        assertThat(GroqRetry.twice(() -> {
            calls.add("x");
            if (calls.size() == 1) throw new java.io.IOException("timeout");
            return "ok";
        })).isEqualTo("ok");
        calls.clear();
        assertThatThrownBy(() -> GroqRetry.twice(() -> {
            calls.add("x");
            throw new java.io.IOException("timeout");
        })).hasMessage("timeout");
        assertThat(calls).hasSize(2);
    }

    // UTCID03
    @Test
    void send_alwaysRateLimited_shouldStopAfterFourAttempts() {
        for (int i = 0; i < 4; i++) answer(429, "1");
        assertThatThrownBy(() -> GroqRetry.send(client, request, waits::add)).hasMessageContaining("429");
        assertThat(waits).hasSize(3);
    }
}
