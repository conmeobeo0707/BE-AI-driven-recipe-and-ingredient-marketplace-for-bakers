package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.client.GeneratedAsset;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VideoNarratorUnitTest {

    private final ShotstackService shotstack = mock(ShotstackService.class);
    private final VideoCosts costs = mock(VideoCosts.class);
    private static final VideoCosts.Payer PAYER = new VideoCosts.Payer(UUID.randomUUID(), null, "Bánh flan", null);
    private final VideoNarrator narrator = new VideoNarrator(shotstack, costs);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(narrator, "pause", Duration.ZERO);
        ReflectionTestUtils.setField(narrator, "timeout", Duration.ofMillis(200));
    }

    private static GeneratedAsset queued(String id) {
        return new GeneratedAsset(id, "queued", null, null);
    }

    private static ResponseStatusException http(HttpStatus status) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "failed",
                new RestClientResponseException("failed", status, status.name(), null, null, null));
    }

    // UTCID01
    @Test
    void speak_linesFinishLater_shouldReturnMeasuredVoicesInOrder() {
        when(shotstack.generate(any(), anyString())).thenReturn(queued("g1"), new GeneratedAsset("g2", "done", "https://cdn/2.mp3", null));
        when(shotstack.getGeneration("g1")).thenReturn(queued("g1"), new GeneratedAsset("g1", "done", "https://cdn/1.mp3", null));
        when(shotstack.mediaSeconds("https://cdn/1.mp3")).thenReturn(6.27);
        when(shotstack.mediaSeconds("https://cdn/2.mp3")).thenReturn(3.1);
        assertThat(narrator.speak(List.of("một", "hai"), PAYER)).containsExactly(
                new VideoNarrator.Voice("https://cdn/1.mp3", 6.27), new VideoNarrator.Voice("https://cdn/2.mp3", 3.1));
        // Only the first line is charged: Shotstack already had the second one.
        verify(costs).quote(argThat(request -> request.toString().contains("một") && !request.toString().contains("hai")));
        verify(costs).record(eq(PAYER), eq("VOICE"), any(), anyString());
    }

    // UTCID02
    @Test
    void speak_rateLimited_shouldTryAgain() {
        when(shotstack.generate(any(), anyString())).thenThrow(http(HttpStatus.TOO_MANY_REQUESTS))
                .thenReturn(new GeneratedAsset("g1", "done", "https://cdn/1.mp3", null));
        when(shotstack.mediaSeconds(anyString())).thenReturn(2.0);
        assertThat(narrator.speak(List.of("một"), PAYER)).containsExactly(new VideoNarrator.Voice("https://cdn/1.mp3", 2));
    }

    // UTCID03
    @Test
    void speak_noCredits_shouldStopTheVideo() {
        when(shotstack.generate(any(), anyString())).thenThrow(
                new com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException("{\"available\":0.01}", null));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> narrator.speak(List.of("một", "hai", "ba"), PAYER))
                .isInstanceOf(VideoStoppedException.class).hasMessageContaining("hiện còn 0,01");
        verify(shotstack, times(1)).generate(any(), anyString());
    }

    // UTCID04
    @Test
    void speak_lineFailsOrNeverFinishes_shouldReturnNullForIt() {
        when(shotstack.generate(any(), anyString())).thenReturn(queued("g1"), queued("g2"));
        when(shotstack.getGeneration("g1")).thenReturn(new GeneratedAsset("g1", "failed", null, "bad"));
        when(shotstack.getGeneration("g2")).thenReturn(queued("g2"));
        assertThat(narrator.speak(List.of("một", "hai"), PAYER)).containsExactly(null, null);
    }
}
