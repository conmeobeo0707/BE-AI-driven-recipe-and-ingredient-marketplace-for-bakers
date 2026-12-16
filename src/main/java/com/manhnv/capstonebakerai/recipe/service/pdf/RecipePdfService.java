package com.manhnv.capstonebakerai.recipe.service.pdf;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecipePdfService {

    private final RecipePdfDataLoader dataLoader;
    private final RecipePdfImageLoader imageLoader;
    private final RecipePdfRenderer renderer;

    public RecipePdfFile export(UUID recipeId) {
        RecipePdfModel model = dataLoader.load(recipeId);
        RecipePdfModel withImages = model.resolveImages(imageLoader.load(imageWidths(model)));
        return new RecipePdfFile(RecipePdfFormatter.fileName(model.title()), renderer.render(withImages));
    }

    static Map<String, Integer> imageWidths(RecipePdfModel model) {
        Map<String, Integer> widths = new LinkedHashMap<>();
        model.stepImageUrls().forEach(url -> widths.put(url, RecipePdfImageLoader.STEP_WIDTH));
        if (model.coverImage() != null) {
            widths.merge(model.coverImage(), RecipePdfImageLoader.COVER_WIDTH, Math::max);
        }
        return widths;
    }
}
