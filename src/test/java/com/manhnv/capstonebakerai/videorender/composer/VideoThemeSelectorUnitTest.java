package com.manhnv.capstonebakerai.videorender.composer;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VideoThemeSelectorUnitTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, String> known = Map.of("whisk_eggs", "hands whisking eggs", "slice_beef", "slicing raw beef");

    private static final DishLook BROWNIE = new DishLook("chocolate_brownie", "glossy dark chocolate batter",
            "dark brownie slab with a thin crackly top", "a square metal pan lined with parchment");

    private List<VideoDesign.StepAction> parse(String value) {
        JsonNode node = json.readTree(value);
        return VideoThemeSelector.parseActions(node, known, BROWNIE);
    }

    // UTCID01
    @Test
    void parseStepActions_knownAndNewCodes_shouldNormalizeAndKeepValidOnes() {
        assertThat(parse("""
                [{"code":"Slice Beef","prompt":"other words"},
                 {"code":"cut_tomato_wedges","prompt":"cutting ripe tomatoes into wedges with a knife"},
                 "whisk_eggs", {"code":"mince_garlic","prompt":"mincing peeled garlic cloves finely"}]
                """)).containsExactly(
                new VideoDesign.StepAction("slice_beef", "slicing raw beef"),
                new VideoDesign.StepAction("cut_tomato_wedges", "cutting ripe tomatoes into wedges with a knife"),
                new VideoDesign.StepAction("whisk_eggs", "hands whisking eggs"),
                new VideoDesign.StepAction("mince_garlic", "mincing peeled garlic cloves finely"));
    }

    // UTCID04
    @Test
    void parseStepActions_tooMany_shouldKeepFirstFive() {
        String many = java.util.stream.IntStream.range(0, 7)
                .mapToObj(i -> "{\"code\":\"action_" + i + "\",\"prompt\":\"doing something number " + i + "\"}")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
        assertThat(parse(many)).extracting(VideoDesign.StepAction::code)
                .containsExactly("action_0", "action_1", "action_2", "action_3", "action_4");
    }

    // UTCID02
    @Test
    void parseStepActions_emptyOrInvalidEntries_shouldReturnEmptyOrNull() {
        assertThat(parse("[]")).isEmpty();
        assertThat(parse("null")).isEmpty();
        assertThat(parse("[\"unknown_code\", {\"code\":\"x\",\"prompt\":\"too short code\"}, {\"code\":\"fry_egg\",\"prompt\":\"\"}]")).isEmpty();
        assertThat(VideoThemeSelector.parseActions(json.missingNode(), known, BROWNIE)).isNull();
    }

    // UTCID03
    @Test
    void parseStepActions_duplicateOrSingleObject_shouldKeepOneEach() {
        assertThat(parse("[\"slice_beef\", \"slice_beef\"]")).hasSize(1);
        assertThat(parse("{\"code\":\"fry_egg\",\"prompt\":\"frying an egg sunny side up in a pan\"}"))
                .containsExactly(new VideoDesign.StepAction("fry_egg", "frying an egg sunny side up in a pan"));
    }

    // UTCID01
    @Test
    void parseStepActions_scenesOfTheDish_shouldAllShowTheSameDish() {
        assertThat(parse("""
                [{"code":"pour","prompt":"pouring the batter into the pan","dish":"raw","pan":true},
                 {"code":"bake","prompt":"sliding the pan into a hot oven.","dish":"raw"},
                 {"code":"cool","prompt":"cooling on a wire rack","dish":"finished","pan":false},
                 {"code":"chocolate_brownie_cut","prompt":"cutting into squares with a knife","dish":"finished"}]
                """)).containsExactly(
                new VideoDesign.StepAction("chocolate_brownie_pour", "pouring the batter into the pan. Dish appearance: "
                        + "glossy dark chocolate batter, in a square metal pan lined with parchment"),
                new VideoDesign.StepAction("chocolate_brownie_bake", "sliding the pan into a hot oven. Dish appearance: "
                        + "glossy dark chocolate batter, in a square metal pan lined with parchment"),
                new VideoDesign.StepAction("chocolate_brownie_cool", "cooling on a wire rack. Dish appearance: "
                        + "dark brownie slab with a thin crackly top"),
                new VideoDesign.StepAction("chocolate_brownie_cut", "cutting into squares with a knife. Dish appearance: "
                        + "dark brownie slab with a thin crackly top"));
    }

    // UTCID01
    @Test
    void onDish_libraryCakeClips_shouldBecomeScenesOfThisDish() {
        Map<String, String> library = Map.of("chocolate_brownie_cut", "the stored brownie cut");
        List<VideoDesign.StepAction> actions = VideoThemeSelector.onDish(List.of(
                new VideoDesign.StepAction("whisk_eggs", "hands whisking eggs"),
                new VideoDesign.StepAction("bake_in_oven", "a tray of unbaked pastries"),
                new VideoDesign.StepAction("slice_and_serve", "slicing a finished cake")), BROWNIE, library);
        assertThat(actions).extracting(VideoDesign.StepAction::code)
                .containsExactly("whisk_eggs", "chocolate_brownie_bake", "chocolate_brownie_cut");
        assertThat(actions.get(0).prompt()).isEqualTo("hands whisking eggs");
        assertThat(actions.get(1).prompt()).contains("glossy dark chocolate batter").doesNotContain("pastries");
        assertThat(VideoThemeSelector.onDish(List.of(new VideoDesign.StepAction("line_pan", "lining a round cake pan")), BROWNIE, library))
                .containsExactly(new VideoDesign.StepAction("chocolate_brownie_line_pan",
                        "hands pressing parchment paper into an empty baking pan. Dish appearance: only the empty pan, "
                                + "a square metal pan lined with parchment"));
        // Already in the library for this dish: the same clip again.
        assertThat(actions.get(2).prompt()).isEqualTo("the stored brownie cut");
    }

    // UTCID02
    @Test
    void parseDish_knownNewOrMissing_shouldReuseDescribeOrFallBackToTitle() {
        Map<String, DishLook> dishes = Map.of(BROWNIE.code(), BROWNIE);
        assertThat(VideoThemeSelector.parseDish(json.readTree("{\"code\":\"chocolate_brownie\",\"finished\":\"other\"}"), dishes, "x"))
                .isEqualTo(BROWNIE);
        assertThat(VideoThemeSelector.parseDish(json.readTree(
                "{\"code\":\"Sponge Cake\",\"raw\":\"pale batter.\",\"finished\":\"tall golden cake\",\"vessel\":\"round tin\"}"), dishes, "x"))
                .isEqualTo(new DishLook("sponge_cake", "pale batter", "tall golden cake", "round tin"));
        DishLook none = VideoThemeSelector.parseDish(json.missingNode(), dishes, "Bánh Bông Lan");
        assertThat(none.code()).isEqualTo("banh_bong_lan");
        assertThat(none.described()).isFalse();
    }

    // UTCID01
    @Test
    void sharedActions_dishClips_shouldNotBeOfferedToOtherRecipes() {
        assertThat(VideoThemeSelector.sharedActions(Map.of("whisk_eggs", "a", "bake_in_oven", "b", "chocolate_brownie_cut", "c"),
                Map.of(BROWNIE.code(), BROWNIE))).containsOnlyKeys("whisk_eggs");
        assertThat(VideoThemeSelector.knownDishesText(Map.of(BROWNIE.code(), BROWNIE), Map.of("chocolate_brownie_cut", "c")))
                .contains("chocolate_brownie: dark brownie slab").contains("(scenes: cut)");
        assertThat(VideoThemeSelector.knownDishesText(Map.of(), Map.of())).contains("(none)");
    }

    // UTCID02
    @Test
    void select_groqFails_shouldStopInsteadOfGuessing() throws Exception {
        com.manhnv.capstonebakerai.videorender.config.VideoThemeProperties properties =
                new com.manhnv.capstonebakerai.videorender.config.VideoThemeProperties();
        properties.setLlmEnabled(true);
        properties.setApiKey("key");
        VideoThemeSelector selector = new VideoThemeSelector(properties, new VideoThemeCatalog(), new VideoActionCatalog(), json);
        java.net.http.HttpClient client = org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        org.mockito.Mockito.when(client.send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new java.io.IOException("timeout"));
        org.springframework.test.util.ReflectionTestUtils.setField(selector, "httpClient", client);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> selector.select(java.util.UUID.randomUUID(), "Muffin", null, null,
                List.of("Nướng bánh"), Map.of(), Map.of()))
                .isInstanceOf(com.manhnv.capstonebakerai.videorender.service.VideoStoppedException.class);
        // Turned off on purpose: guessed from keywords, as before.
        properties.setLlmEnabled(false);
        assertThat(selector.select(java.util.UUID.randomUUID(), "Muffin", null, null, List.of("Nướng bánh"),
                new VideoActionCatalog().builtIn(), Map.of()).stepActions()).hasSize(1);
    }

    // UTCID01
    @Test
    void knownActionsText_libraryActions_shouldListCodeWithWhatClipShows() {
        Map<String, String> actions = new java.util.LinkedHashMap<>();
        actions.put("whisk_eggs", "hands whisking   plain eggs\nin a glass bowl");
        actions.put("slice_beef", "x".repeat(300));
        String text = VideoThemeSelector.knownActionsText(actions);
        // The LLM sees that whisk_eggs shows plain eggs, so it won't reuse it for colored ones.
        assertThat(text).contains("whisk_eggs: hands whisking plain eggs in a glass bowl");
        assertThat(text.lines()).hasSize(2);
        assertThat(text.lines().toList().get(1).trim()).isEqualTo("slice_beef: " + "x".repeat(100));
        assertThat(VideoThemeSelector.knownActionsText(Map.of())).contains("(none)");
    }
}
