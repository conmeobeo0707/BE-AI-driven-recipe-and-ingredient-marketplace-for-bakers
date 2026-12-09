package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecipePdfFormatterTest {

    @Test
    void numberDropsTrailingZerosAndUsesDecimalComma() {
        assertEquals("250", RecipePdfFormatter.number(new BigDecimal("250.000")));
        assertEquals("1,5", RecipePdfFormatter.number(new BigDecimal("1.50")));
        assertEquals("100", RecipePdfFormatter.number(new BigDecimal("1E+2")));
        assertNull(RecipePdfFormatter.number(null));
    }

    @Test
    void amountCombinesQuantityAndUnit() {
        assertEquals("250 g", RecipePdfFormatter.amount(new BigDecimal("250"), "g"));
        assertEquals("2", RecipePdfFormatter.amount(new BigDecimal("2"), " "));
        assertEquals("vừa đủ", RecipePdfFormatter.amount(null, "vừa đủ"));
        assertNull(RecipePdfFormatter.amount(null, null));
    }

    @Test
    void durationIsHumanReadable() {
        assertEquals("45 phút", RecipePdfFormatter.duration(45));
        assertEquals("2 giờ", RecipePdfFormatter.duration(120));
        assertEquals("1 giờ 15 phút", RecipePdfFormatter.duration(75));
        assertNull(RecipePdfFormatter.duration(0));
        assertNull(RecipePdfFormatter.duration(null));
    }

    @Test
    void totalMinutesTreatsMissingPartAsZero() {
        assertEquals(30, RecipePdfFormatter.totalMinutes(30, null));
        assertEquals(75, RecipePdfFormatter.totalMinutes(30, 45));
        assertNull(RecipePdfFormatter.totalMinutes(null, null));
    }

    @Test
    void difficultyAndRatingAreLocalized() {
        assertEquals("Trung bình", RecipePdfFormatter.difficulty(DifficultyEnum.MEDIUM));
        assertEquals("4,7/5 (12 đánh giá)", RecipePdfFormatter.rating(new BigDecimal("4.66"), 12L));
        assertNull(RecipePdfFormatter.rating(new BigDecimal("4.5"), 0L));
    }

    @Test
    void fileNameIsAsciiSlug() {
        assertEquals("banh-bong-lan-trung-muoi.pdf", RecipePdfFormatter.fileName("Bánh bông lan trứng muối"));
        assertEquals("dau-do-chocolate-100.pdf", RecipePdfFormatter.fileName("  Đậu đỏ & Chocolate 100%  "));
        assertEquals("recipe.pdf", RecipePdfFormatter.fileName("!!!"));
        assertEquals("recipe.pdf", RecipePdfFormatter.fileName(null));
    }
}
