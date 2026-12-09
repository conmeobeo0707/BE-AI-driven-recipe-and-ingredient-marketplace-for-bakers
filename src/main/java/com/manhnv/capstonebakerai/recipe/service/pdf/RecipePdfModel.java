package com.manhnv.capstonebakerai.recipe.service.pdf;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record RecipePdfModel(
        String title,
        String category,
        String author,
        String description,
        String coverImage,
        List<RecipePdfFact> facts,
        List<RecipePdfItem> ingredients,
        List<RecipePdfItem> tools,
        List<RecipePdfStep> steps
) {

    public Set<String> stepImageUrls() {
        Set<String> urls = new LinkedHashSet<>();
        steps.forEach(step -> urls.addAll(step.images()));
        return urls;
    }

    public RecipePdfModel resolveImages(Map<String, String> dataUris) {
        return new RecipePdfModel(
                title,
                category,
                author,
                description,
                coverImage == null ? null : dataUris.get(coverImage),
                facts,
                ingredients,
                tools,
                steps.stream().map(step -> step.resolveImages(dataUris)).toList());
    }
}
