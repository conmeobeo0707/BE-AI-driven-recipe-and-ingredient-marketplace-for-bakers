package com.manhnv.capstonebakerai.videorender.composer;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VideoScriptWriterUnitTest {

    private final JsonMapper json = JsonMapper.builder().build();

    private static VideoScriptWriter.ScriptInput input(int... segments) {
        List<VideoScriptWriter.StepInput> steps = java.util.Arrays.stream(segments)
                .mapToObj(n -> new VideoScriptWriter.StepInput("nấu", 10, "Đánh trứng", "", List.of("Trứng"), List.of(),
                        n == 1 ? List.of() : java.util.Collections.nCopies(n, "cracking eggs")))
                .toList();
        return new VideoScriptWriter.ScriptInput("Bánh flan", "Bánh", "Mềm mịn", 10, 30, 4, "dễ",
                List.of("4 quả Trứng"), List.of("1 Nồi"), steps);
    }

    // UTCID01
    @Test
    void parseScript_validReply_shouldTidyTextAndClampSeconds() {
        VideoScript script = VideoScriptWriter.parse(json.readTree("""
                {"intro":{"text":"  Xin   chào!  ","seconds":12},"overview":{"text":"Tổng quan.","seconds":"8"},
                 "tools":{"text":"","seconds":5},"ingredients":{"text":"Trứng và sữa.","seconds":-3},
                 "steps":[[{"text":"Bước 1, đánh trứng.","seconds":5},{"text":"Lọc hỗn hợp.","seconds":6}],
                          [{"text":"Bước 2, hấp.","seconds":7}]],
                 "outro":{"text":"Chúc ngon miệng.","seconds":999}}
                """), input(2, 1));
        assertThat(script.intro()).isEqualTo(new VideoScript.Line("Xin chào!", 12));
        assertThat(script.overview().seconds()).isEqualTo(8);
        assertThat(script.tools()).isNull();
        assertThat(script.ingredients().seconds()).isZero();
        assertThat(script.outro().seconds()).isEqualTo(40);
        assertThat(script.steps()).hasSize(2);
        assertThat(script.steps().get(0)).extracting(VideoScript.Line::text).containsExactly("Bước 1, đánh trứng.", "Lọc hỗn hợp.");
    }

    // UTCID02
    @Test
    void parseScript_missingOrWrongLines_shouldFallBackToTemplate() {
        // Step 1 asked for 2 lines but got 1: that step keeps the template; step 2 is missing.
        VideoScript script = VideoScriptWriter.parse(json.readTree("""
                {"intro":{"text":"Xin chào","seconds":10},"steps":[[{"text":"Bước 1.","seconds":5}]]}
                """), input(2, 1));
        assertThat(script.steps()).containsExactly(null, null);
        assertThat(VideoScriptWriter.parse(json.readTree("{\"steps\":[]}"), input(1))).isNull();
        assertThat(VideoScriptWriter.parse(json.readTree("[]"), input(1))).isNull();
    }

    // UTCID01
    @Test
    void recipeText_recipe_shouldListTitleIngredientsAndLineCounts() {
        String text = VideoScriptWriter.recipeText(input(3));
        assertThat(text).contains("Title: Bánh flan").contains("Ingredients: 4 quả Trứng").contains("lines: 3").contains("Line 3 shows: cracking eggs");
    }
}
