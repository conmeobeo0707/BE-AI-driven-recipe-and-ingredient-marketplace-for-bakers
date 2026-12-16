package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.Locale;

final class RecipePdfFormatter {

    private static final int MAX_FILE_NAME_LENGTH = 80;

    private RecipePdfFormatter() {
    }

    static String number(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    static String amount(BigDecimal quantity, String unit) {
        String number = number(quantity);
        boolean hasUnit = unit != null && !unit.isBlank();
        if (number == null) {
            return hasUnit ? unit.trim() : null;
        }
        return hasUnit ? number + " " + unit.trim() : number;
    }

    static String duration(Integer minutes) {
        if (minutes == null || minutes <= 0) {
            return null;
        }
        int hours = minutes / 60;
        int rest = minutes % 60;
        if (hours == 0) {
            return rest + " phút";
        }
        return rest == 0 ? hours + " giờ" : hours + " giờ " + rest + " phút";
    }

    static Integer totalMinutes(Integer prep, Integer cook) {
        if (prep == null && cook == null) {
            return null;
        }
        return (prep == null ? 0 : prep) + (cook == null ? 0 : cook);
    }

    static String difficulty(DifficultyEnum difficulty) {
        if (difficulty == null) {
            return null;
        }
        return switch (difficulty) {
            case EASY -> "Dễ";
            case MEDIUM -> "Trung bình";
            case HARD -> "Khó";
        };
    }

    static String rating(BigDecimal average, Long count) {
        if (average == null || count == null || count <= 0) {
            return null;
        }
        return number(average.setScale(1, RoundingMode.HALF_UP)) + "/5 (" + count + " đánh giá)";
    }

    static String fileName(String title) {
        String base = title == null ? "" : Normalizer.normalize(title, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (base.length() > MAX_FILE_NAME_LENGTH) {
            base = base.substring(0, MAX_FILE_NAME_LENGTH).replaceAll("-+$", "");
        }
        return (base.isEmpty() ? "recipe" : base) + ".pdf";
    }
}
