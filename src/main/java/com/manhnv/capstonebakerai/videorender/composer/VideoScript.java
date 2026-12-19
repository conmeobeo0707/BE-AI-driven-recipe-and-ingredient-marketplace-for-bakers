package com.manhnv.capstonebakerai.videorender.composer;

import java.util.List;

/**
 * Voice-over script of a recipe video written by the LLM: what the voice says in each part and how many seconds
 * that part stays on screen. {@code steps.get(i)} holds one line per narration segment of step i (one segment per
 * planned AI clip, or a single one for a step shown as a slide); a null entry means the LLM's lines for that step
 * were unusable and the step keeps its template narration. Any null part keeps its template narration too.
 */
public record VideoScript(Line intro, Line overview, Line tools, Line ingredients, List<List<Line>> steps, Line outro) {

    /** One narration segment: Vietnamese text read by the TTS voice and the seconds the segment lasts. */
    public record Line(String text, double seconds) { }
}
