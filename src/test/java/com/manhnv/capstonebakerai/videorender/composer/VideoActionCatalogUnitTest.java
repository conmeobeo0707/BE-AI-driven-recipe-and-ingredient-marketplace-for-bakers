package com.manhnv.capstonebakerai.videorender.composer;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VideoActionCatalogUnitTest {

    private final VideoActionCatalog catalog = new VideoActionCatalog();

    // UTCID01
    @Test
    void guessAction_bakingInstructions_shouldReturnMatchingAction() {
        assertThat(catalog.guess("Làm nóng lò ở 180°C trong 10 phút")).isEqualTo("preheat_oven");
        assertThat(catalog.guess("Rây bột mì và bột nở vào âu")).isEqualTo("sift_flour");
        assertThat(catalog.guess("Đánh trứng với đường cho tan")).isEqualTo("whisk_eggs");
        assertThat(catalog.guess("Đánh bông kem tươi đến khi chóp mềm")).isEqualTo("whip_cream");
        assertThat(catalog.guess("Nhào bột khoảng 10 phút")).isEqualTo("knead_dough");
        assertThat(catalog.guess("Đổ hỗn hợp vào khuôn đã lót giấy nến")).isEqualTo("line_pan");
        assertThat(catalog.guess("Nướng bánh 25 phút")).isEqualTo("bake_in_oven");
        assertThat(catalog.guess("Hấp flan lửa nhỏ 30 phút")).isEqualTo("steam");
    }

    // UTCID02
    @Test
    void guessAction_emptyNullOrUnrelatedText_shouldReturnNull() {
        assertThat(catalog.guess("")).isNull();
        assertThat(catalog.guess(null)).isNull();
        assertThat(catalog.guess("Chúc bạn thành công")).isNull();
    }

    // UTCID01
    @Test
    void actionPrompt_description_shouldBuildCapitalizedShotPrompt() {
        String prompt = VideoActionCatalog.prompt("hands kneading dough.", 1);
        assertThat(prompt).startsWith("Hands kneading dough. Overhead top-down shot. Realistic home baking footage")
                .contains("no text").endsWith(".");
        assertThat(VideoActionCatalog.prompt("x y", 3)).contains("Close-up shot");
        assertThat(catalog.builtIn()).hasSizeGreaterThan(30).containsKey("pipe_cream");
    }
}
