package com.manhnv.capstonebakerai.videoextraction.client;

/** The caller no longer wants the recipe, so no further model is called. */
public class ExtractionCancelledException extends RuntimeException {

    public ExtractionCancelledException() {
        super("Recipe extraction is no longer wanted", null, false, false);
    }
}
