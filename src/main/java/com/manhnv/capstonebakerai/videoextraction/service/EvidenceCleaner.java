package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.client.RawExtractedRecipe;
import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.EvidenceChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Keeps only the evidence that can be shown: a known channel, a valid mm:ss and a short text. */
final class EvidenceCleaner {

    private static final int MAX_EVIDENCE = 2;
    private static final int MAX_TEXT = 80;
    private static final Pattern TIME = Pattern.compile("(?:(\\d{1,2}):)?(\\d{1,3}):([0-5]\\d)");

    private EvidenceCleaner() {
    }

    /** At most 2 items, one per channel; the first of a channel wins. */
    static List<RecipeQualityResponse.Evidence> clean(List<RawExtractedRecipe.Evidence> raw) {
        List<RecipeQualityResponse.Evidence> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        for (RawExtractedRecipe.Evidence item : raw) {
            EvidenceChannel channel = item == null ? null : channel(item.channel());
            String at = item == null ? null : time(item.at());
            if (channel != null && at != null && result.size() < MAX_EVIDENCE
                    && result.stream().noneMatch(kept -> kept.channel() == channel)) {
                result.add(new RecipeQualityResponse.Evidence(channel, at,
                        ExtractedRecipeSanitizer.clean(item.text(), MAX_TEXT)));
            }
        }
        return List.copyOf(result);
    }

    static List<EvidenceChannel> channels(List<String> raw) {
        return raw == null ? List.of() : raw.stream()
                .map(EvidenceCleaner::channel)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /** mm:ss, also for h:mm:ss input (1:02:03 becomes 62:03); null when it is not a time. */
    static String time(String raw) {
        Matcher matcher = TIME.matcher(raw == null ? "" : raw.strip());
        if (!matcher.matches()) {
            return null;
        }
        int minutes = Integer.parseInt(matcher.group(2))
                + (matcher.group(1) == null ? 0 : 60 * Integer.parseInt(matcher.group(1)));
        return String.format(Locale.ROOT, "%02d:%s", minutes, matcher.group(3));
    }

    /** {@code to} as mm:ss, or null when it is missing or before {@code from}. */
    static String end(String from, String to) {
        String end = time(to);
        return from == null || end == null || seconds(end) < seconds(from) ? null : end;
    }

    static boolean onlySeen(List<RecipeQualityResponse.Evidence> evidence) {
        return !evidence.isEmpty() && evidence.stream().allMatch(item -> item.channel() == EvidenceChannel.VISUAL);
    }

    private static int seconds(String time) {
        int colon = time.indexOf(':');
        return Integer.parseInt(time.substring(0, colon)) * 60 + Integer.parseInt(time.substring(colon + 1));
    }

    private static EvidenceChannel channel(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return EvidenceChannel.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
