package com.manhnv.capstonebakerai.videorender.composer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One-line subtitles taken from the script itself (so the words are always right), shown in the free band under
 * the slides. Each narration line is cut into short cues that share its voice time by spoken length.
 */
public final class VideoSubtitles {

    private static final int MAX_CHARS = 64;
    /** A sentence shorter than this ("Bước 1.") shares a cue with the next one. */
    private static final int SHORT_CHARS = 24;
    private static final int CENTER_Y = 1022;

    /**
     * Shotstack's own fonts lack Vietnamese letters (ư, ế, đ...), so the edit must load this one
     * ({@code app.shotstack.subtitle-font-url}).
     */
    private static final String FONT_FAMILY = "BeVietnamPro-Medium";

    public record Cue(String text, double start, double seconds) { }

    private VideoSubtitles() { }

    /** @param seconds how long the voice speaks the text */
    public static List<Cue> cues(String text, double start, double seconds) {
        List<String> parts = split(text);
        double total = parts.stream().mapToDouble(VideoSubtitles::weight).sum();
        List<Cue> cues = new ArrayList<>(parts.size());
        double at = start;
        for (String part : parts) {
            double length = seconds * weight(part) / total;
            cues.add(new Cue(part, at, length));
            at += length;
        }
        return cues;
    }

    /** The Shotstack clip of a cue. */
    public static Map<String, Object> clip(Cue cue) {
        Map<String, Object> asset = new LinkedHashMap<>();
        asset.put("type", "rich-text");
        asset.put("text", cue.text());
        asset.put("font", Map.of("family", FONT_FAMILY, "size", 36, "color", "#FFFFFF"));
        asset.put("background", Map.of("color", "#1F1A17", "opacity", 0.78, "borderRadius", 14, "wrap", true));
        asset.put("padding", 12);
        asset.put("align", Map.of("horizontal", "center", "vertical", "middle"));

        double start = round(cue.start());
        Map<String, Object> clip = new LinkedHashMap<>();
        clip.put("asset", asset);
        clip.put("start", start);
        // From the rounded ends, so one cue never overlaps the next.
        clip.put("length", round(round(cue.start() + cue.seconds()) - start));
        clip.put("width", 1760);
        clip.put("height", 80);
        clip.put("position", "center");
        clip.put("offset", Map.of("x", 0, "y", VideoSlides.offsetY(CENTER_Y)));
        return clip;
    }

    private static List<String> split(String text) {
        List<String> sentences = new ArrayList<>();
        for (String sentence : text.trim().split("(?<=[.!?…])\\s+")) {
            int last = sentences.size() - 1;
            if (last >= 0 && sentences.get(last).length() < SHORT_CHARS) {
                sentences.set(last, sentences.get(last) + " " + sentence);
            } else {
                sentences.add(sentence);
            }
        }
        List<String> parts = new ArrayList<>();
        for (String sentence : sentences) {
            // Pieces of similar length, so no cue is left with a single word.
            double pieces = Math.max(1, Math.ceil(sentence.length() / (double) (MAX_CHARS - 8)));
            int target = (int) Math.ceil(sentence.length() / pieces);
            StringBuilder line = new StringBuilder();
            for (String word : sentence.split("\\s+")) {
                if (!line.isEmpty() && (line.length() >= target || line.length() + 1 + word.length() > MAX_CHARS)) {
                    parts.add(line.toString());
                    line.setLength(0);
                }
                if (!line.isEmpty()) line.append(' ');
                line.append(word);
            }
            if (!line.isEmpty()) parts.add(line.toString());
        }
        return parts;
    }

    private static double weight(String text) {
        return Math.max(1, SpeechText.normalize(text).length());
    }

    private static double round(double seconds) {
        return Math.round(seconds * 100) / 100.0;
    }
}
