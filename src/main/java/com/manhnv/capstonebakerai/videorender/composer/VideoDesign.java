package com.manhnv.capstonebakerai.videorender.composer;

import java.util.List;

/**
 * Look of a recipe video: theme, one SVG icon per step (its slide is shown when the step has no clip) and,
 * per step, the hands-on actions it shows in the order they happen (empty when nothing visible happens). {@code dish} is null when
 * nobody described it.
 */
public record VideoDesign(VideoTheme theme, List<String> stepIcons, List<List<StepAction>> stepActions,
                          DishLook dish) {

    /**
     * An action of the clip library: its code (e.g. {@code slice_beef}) and its angle-less English prompt,
     * which names the ingredient so the AI clip shows what the step really does.
     */
    public record StepAction(String code, String prompt) { }

    public VideoDesign(VideoTheme theme, List<String> stepIcons, List<List<StepAction>> stepActions) {
        this(theme, stepIcons, stepActions, null);
    }

    public VideoDesign(VideoTheme theme, List<String> stepIcons) {
        this(theme, stepIcons, List.of());
    }
}
