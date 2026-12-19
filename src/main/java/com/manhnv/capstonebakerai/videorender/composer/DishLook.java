package com.manhnv.capstonebakerai.videorender.composer;

/**
 * What a recipe's own dish looks like, in English, so every clip that shows it (poured, baked, cooled, cut...)
 * shows the same one. Clips of the dish are kept under {@code <dish code>_<scene>} and reused only by recipes of
 * the same dish.
 *
 * @param raw      before cooking (e.g. glossy dark chocolate batter)
 * @param finished once done and still whole (e.g. dark fudgy brownie slab with a thin crackly top)
 * @param vessel   the pan, tin or bowl it is made in
 */
public record DishLook(String code, String raw, String finished, String vessel) {

    public static final int MAX_TEXT_CHARS = 160;
    static final int MAX_CODE_CHARS = 36;
    private static final String MARKER = ". Dish appearance: ";

    /** False when the LLM gave no description (the code then only keeps the clips of this dish apart). */
    public boolean described() {
        return !raw.isBlank() || !finished.isBlank();
    }

    String clipCode(String scene) {
        String code = code() + "_" + (scene.startsWith(code() + "_") ? scene.substring(code().length() + 1) : scene);
        return code.length() <= 64 ? code : code.substring(0, 64);
    }

    /** The action on this dish, followed by how the dish (and its pan, when visible) looks. */
    String prompt(String action, boolean cooked, boolean inVessel) {
        String look = cooked ? finished : raw;
        if (look.isBlank()) look = cooked ? raw : finished;
        if (look.isBlank()) return action;
        return action.trim().replaceAll("[.\\s]+$", "") + MARKER + look
                + (inVessel && !vessel.isBlank() ? ", in " + vessel : "");
    }

    String emptyPanPrompt() {
        return "hands pressing parchment paper into an empty baking pan" + MARKER + "only the empty pan, " + vessel;
    }

    /** The action alone, without the appearance added by {@link #prompt}. */
    public static String action(String prompt) {
        int at = prompt.indexOf(MARKER);
        return at < 0 ? prompt : prompt.substring(0, at);
    }
}
