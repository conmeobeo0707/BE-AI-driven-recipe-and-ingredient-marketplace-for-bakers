package com.manhnv.capstonebakerai.recipe.service.pdf;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public record RecipePdfStep(
        int number,
        String instruction,
        String duration,
        String notes,
        String ingredients,
        String tools,
        List<String> images
) {

    RecipePdfStep resolveImages(Map<String, String> dataUris) {
        List<String> resolved = images.stream().map(dataUris::get).filter(Objects::nonNull).toList();
        return new RecipePdfStep(number, instruction, duration, notes, ingredients, tools, resolved);
    }
}
