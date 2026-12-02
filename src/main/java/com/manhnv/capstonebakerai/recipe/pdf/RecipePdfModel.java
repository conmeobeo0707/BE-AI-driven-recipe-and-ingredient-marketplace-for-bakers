package com.manhnv.capstonebakerai.recipe.pdf;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record RecipePdfModel(
        String title,
        String subtitle,
        String description,
        String coverImage,
        List<RecipePdfFact> facts,
        List<RecipePdfItem> ingredients,
        List<RecipePdfItem> tools,
        List<RecipePdfStepGroup> stepGroups
) {

    public Set<String> stepImageUrls() {
        Set<String> urls = new LinkedHashSet<>();
        stepGroups.forEach(group -> group.steps().forEach(step -> urls.addAll(step.images())));
        return urls;
    }

    public RecipePdfModel resolveImages(Map<String, String> dataUris) {
        return new RecipePdfModel(
                title,
                subtitle,
                description,
                coverImage == null ? null : dataUris.get(coverImage),
                facts,
                ingredients,
                tools,
                stepGroups.stream().map(group -> group.resolveImages(dataUris)).toList());
    }
}
