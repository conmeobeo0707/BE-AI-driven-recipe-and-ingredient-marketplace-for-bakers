package com.manhnv.capstonebakerai.common.helper;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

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

    // The same order inside PostgreSQL, for lists that are paged by the database: the database collation
    // is C.UTF-8 (code-point order), so ORDER BY name alone has the problem above. The ICU collation
    // "vi-VN-x-icu" ships with PostgreSQL built with ICU (Neon, the Windows installer). Keep the
    // pg_catalog prefix: in a @Formula Hibernate would put the table alias before a bare "vi-VN-x-icu".
    public static final String SQL_NAME_SORT_KEY = "name COLLATE pg_catalog.\"vi-VN-x-icu\"";

    // Entity attribute mapped to SQL_NAME_SORT_KEY with @Formula; sort on it instead of "name".
    public static final String NAME_SORT_KEY = "nameSortKey";

    private VietnameseOrder() {
    }

    // Same page, with a sort on "name" moved to the Vietnamese sort key; other sort properties stay as given.
    public static Pageable sortNameInVietnamese(Pageable pageable) {
        Sort sort = Sort.by(pageable.getSort().stream()
                .map(order -> "name".equals(order.getProperty()) ? order.withProperty(NAME_SORT_KEY) : order)
                .toList());
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }
}
