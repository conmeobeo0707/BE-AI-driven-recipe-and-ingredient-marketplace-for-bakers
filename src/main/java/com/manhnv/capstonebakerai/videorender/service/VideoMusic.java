package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Quiet background music under the voice, played again from the start until the video ends. */
@Slf4j
@Service
@RequiredArgsConstructor
public class VideoMusic {

    /** A last repeat shorter than this is left out: the music would only start and stop. */
    private static final double MIN_REPEAT_SECONDS = 3;

    private final ShotstackService shotstackService;

    /** Public audio files; empty: no music. */
    @Value("${app.shotstack.music-urls:}")
    private List<String> urls = List.of();

    /** From 0 to 1; the voice plays at 1. */
    @Value("${app.shotstack.music-volume:0.1}")
    private double volume = 0.1;

    private final Map<String, Double> lengths = new ConcurrentHashMap<>();

    /**
     * Shotstack clips covering the whole video; a recipe always gets the same track. Empty when there is no music
     * or its file can't be read: the video is then made without it.
     */
    public List<Map<String, Object>> clips(UUID recipeId, double videoSeconds) {
        List<String> tracks = urls.stream().map(String::trim).filter(url -> url.startsWith("http")).toList();
        if (tracks.isEmpty()) return List.of();
        String url = tracks.get(Math.floorMod(recipeId.hashCode(), tracks.size()));
        double length = lengthOf(url);
        if (length < MIN_REPEAT_SECONDS) return List.of();

        List<Map<String, Object>> clips = new ArrayList<>();
        double start = 0;
        boolean last = false;
        while (!last) {
            double seconds = Math.min(length, videoSeconds - start);
            last = videoSeconds - start - seconds < MIN_REPEAT_SECONDS;
            clips.add(clip(url, start, seconds, last));
            start += seconds;
        }
        return clips;
    }

    private double lengthOf(String url) {
        Double known = lengths.get(url);
        if (known != null) return known;
        try {
            // Rounded down, so a repeat never waits for the end of the file.
            double seconds = Math.floor(shotstackService.mediaSeconds(url) * 100) / 100;
            if (seconds > 0) lengths.put(url, seconds);
            else log.warn("Background music {} has no length, video is made without it", url);
            return seconds;
        } catch (RuntimeException e) {
            log.warn("Could not read background music {}, video is made without it", url, e);
            return 0;
        }
    }

    private Map<String, Object> clip(String url, double start, double seconds, boolean last) {
        Map<String, Object> asset = new LinkedHashMap<>();
        asset.put("type", "audio");
        asset.put("src", url);
        asset.put("volume", volume);
        if (last) asset.put("effect", "fadeOut");
        Map<String, Object> clip = new LinkedHashMap<>();
        clip.put("asset", asset);
        clip.put("start", round(start));
        // From the rounded ends, so one repeat never overlaps the next.
        clip.put("length", round(round(start + seconds) - round(start)));
        return clip;
    }

    private static double round(double seconds) {
        return Math.round(seconds * 100) / 100.0;
    }
}
