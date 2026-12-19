package com.manhnv.capstonebakerai.videorender.composer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Rewrites recipe shorthand the way it is said in Vietnamese ("180°C" becomes "180 độ C", "450g" becomes
 * "450 gam"), so the TTS voice reads it well and its length can be estimated from the text it really speaks.
 * Only for narration: slides keep the short form.
 */
public final class SpeechText {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String[] NUMBERS = {"không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín", "mười"};

    private static final Pattern MIXED_FRACTION = Pattern.compile("(?<![\\d/.,])(\\d{1,3})\\s+(\\d{1,2})/(\\d{1,2})(?![\\d/])");
    private static final Pattern FRACTION = Pattern.compile("(?<![\\d/.,])(\\d{1,2})/(\\d{1,2})(?![\\d/])");
    private static final Pattern DEGREES = Pattern.compile("(\\d)\\s*(?:°|º|độ)\\s*([CF])(?![\\p{L}\\d])", FLAGS);
    private static final Pattern BARE_DEGREES = Pattern.compile("(\\d)\\s*[°º]");
    private static final Pattern RANGE = Pattern.compile("(\\d|độ [CF])\\s*[-–—]\\s*(?=\\d)");

    private static final Map<String, String> VULGAR_FRACTIONS = Map.of(
            "½", "1/2", "¼", "1/4", "¾", "3/4", "⅓", "1/3", "⅔", "2/3", "⅛", "1/8");

    private static final Map<String, String> UNITS = new LinkedHashMap<>();
    static {
        UNITS.put("kg", "ki lô gam");
        UNITS.put("mg", "mi li gam");
        UNITS.put("gr|g", "gam");
        UNITS.put("ml", "mi li lít");
        UNITS.put("l", "lít");
        UNITS.put("cm", "xen ti mét");
        UNITS.put("mm", "mi li mét");
        UNITS.put("tbsp", "muỗng canh");
        UNITS.put("tsp", "muỗng cà phê");
    }
    private static final Map<Pattern, String> UNIT_PATTERNS = new LinkedHashMap<>();
    static {
        // Only right after a number, and as a whole word: "450g" but not "4 gói".
        UNITS.forEach((unit, spoken) ->
                UNIT_PATTERNS.put(Pattern.compile("(\\d)\\s*(?:" + unit + ")(?![\\p{L}\\d])", FLAGS), "$1 " + spoken));
    }

    private SpeechText() { }

    public static String normalize(String text) {
        if (text == null || text.isBlank()) return text;
        String out = text;
        for (Map.Entry<String, String> entry : VULGAR_FRACTIONS.entrySet()) {
            // "1½" is one and a half, not 11/2.
            out = out.replaceAll("(?<=\\d)" + entry.getKey(), " " + entry.getValue()).replace(entry.getKey(), entry.getValue());
        }
        out = DEGREES.matcher(out).replaceAll(m -> m.group(1) + " độ " + m.group(2).toUpperCase());
        out = BARE_DEGREES.matcher(out).replaceAll("$1 độ");
        out = RANGE.matcher(out).replaceAll("$1 đến ");
        for (Map.Entry<Pattern, String> unit : UNIT_PATTERNS.entrySet()) {
            out = unit.getKey().matcher(out).replaceAll(unit.getValue());
        }
        out = MIXED_FRACTION.matcher(out).replaceAll(m -> number(m.group(1)) + " và " + fraction(m, 2));
        out = FRACTION.matcher(out).replaceAll(m -> fraction(m, 1));
        return out.replaceAll("(\\d)\\s*%", "$1 phần trăm");
    }

    private static String fraction(MatchResult match, int group) {
        return number(match.group(group)) + " phần " + number(match.group(group + 1));
    }

    private static String number(String digits) {
        int value = Integer.parseInt(digits);
        return value < NUMBERS.length ? NUMBERS[value] : digits;
    }
}
