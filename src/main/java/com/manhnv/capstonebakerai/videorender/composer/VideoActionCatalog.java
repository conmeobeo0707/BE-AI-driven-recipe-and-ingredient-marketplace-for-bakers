package com.manhnv.capstonebakerai.videorender.composer;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Built-in hands-on baking actions of the AI clip library (the LLM adds ingredient-specific ones, e.g. slice_beef).
 * Each action is generated once per camera angle ({@link #VARIANTS}) and then reused by every recipe
 * whose steps show that action, so the AI cost is paid once per clip, not once per video.
 */
@Component
public class VideoActionCatalog {

    /** Camera angles of the clip variants; a long step plays its action's variants one after another. */
    public static final List<String> VARIANTS = List.of(
            "close-up shot at eye level",
            "overhead top-down shot",
            "side angle shot with shallow depth of field");

    private static final String STYLE = "Realistic home baking footage, only hands visible, bright clean kitchen, "
            + "soft natural light, smooth slow camera movement, no text, no faces, no logos, no watermark";

    public record Action(String code, Pattern keywords, String prompt) { }

    /** Checked in order by {@link #guess}: put the more specific actions before the generic ones. */
    private static final List<Action> ACTIONS = List.of(
            action("preheat_oven", "lam nong lo|lam nong truoc|bat lo|preheat",
                    "a hand turning the dial of a home oven, the oven light turning on with a warm glow inside"),
            action("test_doneness", "que tam|que go|tam xien|kiem tra (banh )?chin",
                    "inserting a wooden skewer into a freshly baked cake and pulling it out clean"),
            action("brush_egg_wash", "quet trung|phet trung|quet (mot )?lop|long do trung len",
                    "brushing golden egg wash onto unbaked pastry with a pastry brush"),
            action("sift_flour", "ray|sang bot|sift",
                    "sifting white flour through a fine mesh sieve into a glass bowl"),
            action("whip_cream", "danh bong|kem tuoi|whipping|bong cung|chop mem|meringue|long trang",
                    "an electric hand mixer whipping cream into soft glossy peaks in a metal bowl"),
            action("cream_butter_sugar", "danh bo|bo (va|voi) duong|bo mem|bo lat",
                    "an electric mixer creaming soft butter and sugar until pale and fluffy in a bowl"),
            action("whisk_eggs", "danh trung|danh tan|dap trung|trung ga|long do",
                    "hands whisking eggs in a glass bowl with a balloon whisk"),
            action("melt_chocolate_butter", "dun chay|tan chay|cach thuy|bo chay|socola chay|chocolate chay",
                    "melting butter and chocolate in a bowl over a pot of simmering water, stirring with a spatula"),
            action("make_caramel", "caramel|thang duong|nau duong",
                    "sugar melting into amber caramel in a small saucepan, gently swirling the pan"),
            action("heat_milk", "dun (nong |am )?sua|sua am|sua nong|ham sua",
                    "warming milk in a small saucepan on the stove with gentle steam"),
            action("strain_mixture", "loc qua|loc hon hop|loc lai|ray hon hop",
                    "straining a smooth custard mixture through a fine sieve into a jug"),
            action("knead_dough", "nhao|nhoi|knead",
                    "hands kneading soft bread dough on a floured wooden counter"),
            action("proof_dough", "u bot|u lan|u khoang|de bot no|no gap doi|proof|nghi bot",
                    "dough rising in a glass bowl covered with a kitchen towel, time-lapse"),
            action("roll_dough", "can bot|can mong|can det|can deu|cay can|roll",
                    "rolling out dough with a wooden rolling pin on a floured surface"),
            action("cut_shapes", "khuon cat|an khuon|cat hinh|cookie cutter",
                    "pressing a cookie cutter into rolled dough and lifting out the shapes"),
            action("shape_dough", "tao hinh|vo vien|chia bot|nan|cuon bot|gap bot",
                    "hands dividing and shaping dough into small round balls on a counter"),
            action("line_pan", "lot giay|giay nen|phet bo (vao |len )?khuon|chong dinh",
                    "lining a round cake pan with parchment paper"),
            action("fill_cupcake_liners", "cupcake|muffin|cup giay|coc giay",
                    "scooping batter into paper cupcake liners in a muffin tin"),
            action("pour_batter", "do (bot|hon hop|phan bot)? ?vao khuon|rot (vao|hon hop|deu)|cho bot vao khuon|dan deu",
                    "pouring cake batter into a lined baking pan and smoothing the top with a spatula"),
            action("pipe_cream", "ban kem|tui ban|bat kem|piping|dui ban|dau ban",
                    "piping swirls of cream frosting with a piping bag and a star nozzle"),
            action("frost_cake", "phu kem|phet kem|trang kem|lam lang|crumb coat",
                    "spreading frosting smoothly around a cake on a turntable with an offset spatula"),
            action("decorate_cake", "trang tri|rac len|xep (trai cay|dau)|topping",
                    "placing fresh strawberries and berries on top of a frosted cake"),
            action("steam", "hap|xung hap|noi hap",
                    "placing ramekins of custard into a steamer pot, steam rising, closing the lid"),
            action("fry", "chien|ran|chao dau",
                    "frying dough in a pan of hot oil until golden brown"),
            action("bake_in_oven", "nuong|cho vao lo|dua vao lo|bake",
                    "sliding a tray of unbaked pastries into a hot oven and closing the oven door, warm light inside"),
            action("chill_fridge", "tu lanh|ngan mat|lam lanh|ngan da|dong lanh|lam set|dong dac",
                    "placing a dessert covered with plastic wrap into the refrigerator"),
            action("cool_on_rack", "de nguoi|lam nguoi|nguoi han|thao khuon|lay ra khoi khuon|ra khuon|gia luoi",
                    "a freshly baked cake cooling on a wire rack with gentle steam rising"),
            action("slice_and_serve", "cat (mieng|lat|banh)|thuong thuc|bay ra dia|phuc vu|dung kem",
                    "slicing a finished cake and placing a slice on a plate"),
            action("chop_ingredients", "cat|thai|bam|bao vo|nao|got vo",
                    "chopping fresh ingredients on a wooden cutting board with a kitchen knife"),
            action("pan_cook", "chao|xao|dun|nau|ap chao|khuay tren lua",
                    "sauteing ingredients in a frying pan on the stove, stirring with a spatula"),
            action("weigh_ingredients", "can (nguyen lieu|bot|duong|bo|sua)|dinh luong|chuan bi (day du |cac )?nguyen lieu|so che",
                    "weighing flour on a digital kitchen scale next to small bowls of prepared ingredients"),
            action("fold_batter", "tron nhe|nhe tay|fold|tron theo",
                    "gently folding whipped egg whites into cake batter with a silicone spatula"),
            action("mix_dry_ingredients", "nguyen lieu kho|tron (deu )?bot",
                    "whisking flour, sugar and baking powder together in a large bowl"),
            action("mix_batter", "tron|khuay|hoa tan|hon hop|mix",
                    "mixing a smooth batter with a whisk in a large mixing bowl"));

    /**
     * A built-in action that shows the recipe's own dish, worded for any dish: its scene code, what to film, and
     * whether the dish is cooked and in its pan.
     */
    public record DishScene(String scene, String prompt, boolean cooked, boolean inVessel) { }

    /** Built-in clips that show some cake or pastry: used only when nobody could describe the recipe's dish. */
    private static final Map<String, DishScene> DISH_SCENES = Map.ofEntries(
            Map.entry("pour_batter", new DishScene("pour", "pouring the batter into its pan and smoothing the top with a spatula", false, true)),
            Map.entry("fill_cupcake_liners", new DishScene("fill_liners", "scooping the batter into paper liners in a muffin tin", false, false)),
            Map.entry("brush_egg_wash", new DishScene("brush_egg_wash", "brushing golden egg wash onto the unbaked dish with a pastry brush", false, true)),
            Map.entry("bake_in_oven", new DishScene("bake", "sliding the dish into a hot home oven and closing the oven door, warm light inside", false, true)),
            Map.entry("steam", new DishScene("steam", "placing the dish into a steamer pot, steam rising, closing the lid", false, true)),
            Map.entry("fry", new DishScene("fry", "frying the dish in a pan of hot oil until golden brown", false, false)),
            Map.entry("test_doneness", new DishScene("test_doneness", "inserting a wooden skewer into the freshly baked dish and pulling it out clean", true, true)),
            Map.entry("chill_fridge", new DishScene("chill", "placing the dish into the refrigerator", true, true)),
            Map.entry("cool_on_rack", new DishScene("cool", "the freshly baked dish cooling on a wire rack with gentle steam rising", true, false)),
            Map.entry("frost_cake", new DishScene("frost", "spreading frosting smoothly over the dish with an offset spatula", true, false)),
            Map.entry("decorate_cake", new DishScene("decorate", "placing the decorations on top of the finished dish", true, false)),
            Map.entry("slice_and_serve", new DishScene("cut", "cutting the finished dish into pieces with a knife on a wooden board", true, false)));

    private static final Map<String, Action> BY_CODE = new LinkedHashMap<>();

    static {
        for (Action action : ACTIONS) BY_CODE.put(action.code(), action);
    }

    private static Action action(String code, String keywords, String prompt) {
        return new Action(code, Pattern.compile(".*\\b(" + keywords + ")\\b.*", Pattern.DOTALL), prompt);
    }

    /** Built-in action codes with their base (angle-less) prompt. */
    public Map<String, String> builtIn() {
        Map<String, String> out = new LinkedHashMap<>();
        BY_CODE.values().forEach(a -> out.put(a.code(), a.prompt()));
        return out;
    }

    /** The dish scene a built-in action stands for; null for an action that looks the same in any recipe. */
    public static DishScene dishScene(String code) {
        return code == null ? null : DISH_SCENES.get(code);
    }

    public boolean isBuiltIn(String code) {
        return code != null && BY_CODE.containsKey(code);
    }

    /** Keyword fallback when the LLM is unavailable; {@code null} when no action matches. */
    public String guess(String instruction) {
        String text = normalize(instruction);
        if (text.isBlank()) return null;
        for (Action action : ACTIONS) {
            if (action.keywords().matcher(text).matches()) return action.code();
        }
        return null;
    }

    /** Full generation prompt of one camera-angle variant of an action. */
    public static String prompt(String basePrompt, int variant) {
        String angle = VARIANTS.get(Math.floorMod(variant, VARIANTS.size()));
        return capitalize(basePrompt.trim().replaceAll("[.\\s]+$", "")) + ". " + capitalize(angle) + ". " + STYLE + ".";
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static String normalize(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }
}
