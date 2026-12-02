package com.manhnv.capstonebakerai.recipe.pdf;

import java.util.List;
import java.util.Map;

public record RecipePdfStepGroup(String title, List<RecipePdfStep> steps) {

    RecipePdfStepGroup resolveImages(Map<String, String> dataUris) {
        return new RecipePdfStepGroup(title, steps.stream().map(step -> step.resolveImages(dataUris)).toList());
    }
}
