package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VideoMusicUnitTest {

    private static final String URL = "https://r2/music/nhac-1.mp3";

    private final ShotstackService shotstack = mock(ShotstackService.class);
    private final VideoMusic music = new VideoMusic(shotstack);

    private List<Map<String, Object>> clips(double videoSeconds, String... urls) {
        ReflectionTestUtils.setField(music, "urls", List.of(urls));
        return music.clips(UUID.randomUUID(), videoSeconds);
    }

    // UTCID01
    @Test
    void clips_videoLongerThanMusic_shouldPlayAgainAndFadeOutAtTheEnd() {
        when(shotstack.mediaSeconds(URL)).thenReturn(180.0);
        List<Map<String, Object>> clips = clips(230.5, URL);
        assertThat(clips).extracting(c -> c.get("start")).containsExactly(0.0, 180.0);
        assertThat(clips).extracting(c -> c.get("length")).containsExactly(180.0, 50.5);
        assertThat(clips.getFirst().toString()).contains("volume=0.1").doesNotContain("fadeOut");
        assertThat(clips.getLast().toString()).contains("fadeOut");
    }

    // UTCID02
    @Test
    void clips_videoShorterThanMusic_shouldCutAtVideoEnd() {
        when(shotstack.mediaSeconds(URL)).thenReturn(180.0);
        List<Map<String, Object>> clips = clips(90, URL);
        assertThat(clips).extracting(c -> c.get("length")).containsExactly(90.0);
        assertThat(clips.getFirst().toString()).contains("fadeOut");
    }

    // UTCID03
    @Test
    void clips_onlyAMomentLeft_shouldNotStartAgain() {
        when(shotstack.mediaSeconds(URL)).thenReturn(180.0);
        List<Map<String, Object>> clips = clips(182, URL);
        assertThat(clips).hasSize(1);
        assertThat(clips.getFirst().toString()).contains("fadeOut");
    }

    // UTCID04
    @Test
    void clips_noMusicConfigured_shouldBeEmpty() {
        assertThat(clips(90)).isEmpty();
        assertThat(clips(90, "/music/nhac-1.mp3")).isEmpty();
        verifyNoInteractions(shotstack);
    }

    // UTCID05
    @Test
    void clips_fileCannotBeRead_shouldMakeVideoWithoutMusic() {
        when(shotstack.mediaSeconds(anyString())).thenThrow(new IllegalStateException("404"));
        assertThat(clips(90, URL)).isEmpty();
    }

    // UTCID06
    @Test
    void clips_severalTracks_shouldKeepTheSameOneForARecipe() {
        when(shotstack.mediaSeconds(anyString())).thenReturn(180.0);
        ReflectionTestUtils.setField(music, "urls", List.of("https://r2/1.mp3", "https://r2/2.mp3"));
        UUID recipe = UUID.randomUUID();
        assertThat(music.clips(recipe, 60)).isEqualTo(music.clips(recipe, 60));
        verify(shotstack, times(1)).mediaSeconds(anyString());
    }
}
