package com.manhnv.capstonebakerai.common.helper;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

// Vietnamese alphabetical order for names shown to users: Đ comes after D, ă/â after a, ô/ơ after o,
// and upper and lower case sit together. Comparing code points (String.CASE_INSENSITIVE_ORDER) puts
// Đ and accented letters after Z.
public final class VietnameseOrder {

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("vi-VN"));

    // Thread-safe: the JDK collator synchronizes compare.
    public static final Comparator<String> NAME = COLLATOR::compare;

    private VietnameseOrder() {
    }
}
