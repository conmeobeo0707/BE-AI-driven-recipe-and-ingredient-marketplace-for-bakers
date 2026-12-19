package com.manhnv.capstonebakerai.videorender.composer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class VideoSubtitlesUnitTest {

    // UTCID01
    @Test
    void cues_longNarration_shouldSplitIntoShortLinesCoveringTheVoice() {
        String text = "Bước 1. Nướng bánh ở 180°C trong khoảng 10-15 phút, cho đến khi mặt bánh vàng đều và có mùi thơm lan khắp bếp. "
                + "Không mở lò trong lúc nướng.";
        List<VideoSubtitles.Cue> cues = VideoSubtitles.cues(text, 5, 12);
        assertThat(String.join(" ", cues.stream().map(VideoSubtitles.Cue::text).toList())).isEqualTo(text);
        assertThat(cues).allSatisfy(cue -> assertThat(cue.text().length()).isBetween(10, 64));
        assertThat(cues.getFirst().start()).isEqualTo(5);
        for (int i = 1; i < cues.size(); i++) {
            assertThat(cues.get(i).start()).isCloseTo(cues.get(i - 1).start() + cues.get(i - 1).seconds(), within(1e-9));
        }
        assertThat(cues.getLast().start() + cues.getLast().seconds()).isCloseTo(17, within(1e-9));
    }

    // UTCID02
    @Test
    void cues_shortSentences_shouldShareOneLine() {
        assertThat(VideoSubtitles.cues("Bước 1. Đập trứng vào bát.", 0, 3)).extracting(VideoSubtitles.Cue::text)
                .containsExactly("Bước 1. Đập trứng vào bát.");
    }
}
