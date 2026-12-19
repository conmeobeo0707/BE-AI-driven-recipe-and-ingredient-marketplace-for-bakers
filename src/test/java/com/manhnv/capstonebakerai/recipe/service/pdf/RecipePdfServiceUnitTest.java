package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class RecipePdfServiceUnitTest {

    private static final String COVER = "https://cdn.test/cover.jpg";
    private static final String STEP_A = "https://cdn.test/step-a.jpg";
    private static final String STEP_B = "https://cdn.test/step-b.jpg";
    private static final byte[] PDF = {37, 80, 68, 70};

    private final RecipePdfDataLoader dataLoader = mock(RecipePdfDataLoader.class);
    private final RecipePdfImageLoader imageLoader = mock(RecipePdfImageLoader.class);
    private final RecipePdfRenderer renderer = mock(RecipePdfRenderer.class);
    private final RecipePdfService service = new RecipePdfService(dataLoader, imageLoader, renderer);
    private final UUID recipeId = UUID.randomUUID();

    private static RecipePdfStep step(int number, List<String> images) {
        return new RecipePdfStep(number, "Bước " + number, null, null, null, null, images);
    }

    private static RecipePdfModel model(String title, String cover, List<RecipePdfStep> steps) {
        return new RecipePdfModel(title, "Bánh ngọt", "Nguyễn Thị Bếp", null, cover, List.of(), List.of(), List.of(), steps);
    }

    private ArgumentCaptor<Map<String, Integer>> widths() {
        ArgumentCaptor<Map<String, Integer>> captor = ArgumentCaptor.forClass(Map.class);
        verify(imageLoader).load(captor.capture());
        return captor;
    }

    private RecipePdfModel rendered() {
        ArgumentCaptor<RecipePdfModel> captor = ArgumentCaptor.forClass(RecipePdfModel.class);
        verify(renderer).render(captor.capture());
        return captor.getValue();
    }

    // UTCID01
    @Test
    void exportRecipePdf_coverAndStepImages_shouldRenderWithLoadedImages() {
        when(dataLoader.load(recipeId)).thenReturn(model("Bánh bông lan trứng muối", COVER,
                List.of(step(1, List.of(STEP_A)), step(2, List.of(STEP_B)))));
        when(imageLoader.load(any())).thenReturn(Map.of(COVER, "data:cover", STEP_A, "data:a", STEP_B, "data:b"));
        when(renderer.render(any())).thenReturn(PDF);
        RecipePdfFile file = service.export(recipeId);
        assertThat(file.fileName()).isEqualTo("banh-bong-lan-trung-muoi.pdf");
        assertThat(file.content()).isEqualTo(PDF);
        assertThat(widths().getValue()).containsExactly(Map.entry(STEP_A, 480), Map.entry(STEP_B, 480), Map.entry(COVER, 720));
        RecipePdfModel model = rendered();
        assertThat(model.coverImage()).isEqualTo("data:cover");
        assertThat(model.steps()).extracting(RecipePdfStep::images).containsExactly(List.of("data:a"), List.of("data:b"));
    }

    // UTCID02
    @Test
    void exportRecipePdf_coverReusedInStep_shouldLoadItOnceAtCoverWidth() {
        when(dataLoader.load(recipeId)).thenReturn(model("Bánh", COVER, List.of(step(1, List.of(COVER, STEP_A)))));
        when(imageLoader.load(any())).thenReturn(Map.of(COVER, "data:cover", STEP_A, "data:a"));
        when(renderer.render(any())).thenReturn(PDF);
        service.export(recipeId);
        assertThat(widths().getValue()).containsOnly(Map.entry(COVER, 720), Map.entry(STEP_A, 480));
    }

    // UTCID03
    @Test
    void exportRecipePdf_noImages_shouldRenderWithoutImages() {
        when(dataLoader.load(recipeId)).thenReturn(model("Trà sữa", null, List.of(step(1, List.of()))));
        when(imageLoader.load(any())).thenReturn(Map.of());
        when(renderer.render(any())).thenReturn(PDF);
        RecipePdfFile file = service.export(recipeId);
        assertThat(widths().getValue()).isEmpty();
        assertThat(rendered().coverImage()).isNull();
        assertThat(file.fileName()).isEqualTo("tra-sua.pdf");
    }

    // UTCID04
    @Test
    void exportRecipePdf_someImagesFailToLoad_shouldSkipThem() {
        when(dataLoader.load(recipeId)).thenReturn(model("Bánh", COVER, List.of(step(1, List.of(STEP_A, STEP_B)))));
        when(imageLoader.load(any())).thenReturn(Map.of(STEP_B, "data:b"));
        when(renderer.render(any())).thenReturn(PDF);
        service.export(recipeId);
        RecipePdfModel model = rendered();
        assertThat(model.coverImage()).isNull();
        assertThat(model.steps().getFirst().images()).containsExactly("data:b");
    }

    // UTCID05
    @Test
    void exportRecipePdf_titleWithSymbols_shouldUseAsciiSlugFileName() {
        when(dataLoader.load(recipeId)).thenReturn(model("  Đậu đỏ & Chocolate 100%  ", null, List.of()));
        when(imageLoader.load(any())).thenReturn(Map.of());
        when(renderer.render(any())).thenReturn(PDF);
        assertThat(service.export(recipeId).fileName()).isEqualTo("dau-do-chocolate-100.pdf");
    }

    // UTCID06
    @Test
    void exportRecipePdf_titleWithoutLettersOrDigits_shouldUseDefaultFileName() {
        when(dataLoader.load(recipeId)).thenReturn(model("!!!", null, List.of()));
        when(imageLoader.load(any())).thenReturn(Map.of());
        when(renderer.render(any())).thenReturn(PDF);
        assertThat(service.export(recipeId).fileName()).isEqualTo("recipe.pdf");
    }

    // UTCID07
    @Test
    void exportRecipePdf_recipeNotFound_shouldThrowWithoutRendering() {
        when(dataLoader.load(recipeId)).thenThrow(new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        assertThatThrownBy(() -> service.export(recipeId)).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeErrorCode.RECIPE_NOT_FOUND));
        verifyNoInteractions(imageLoader, renderer);
    }

    // UTCID08
    @Test
    void exportRecipePdf_rendererFails_shouldThrowExportFailed() {
        when(dataLoader.load(recipeId)).thenReturn(model("Bánh", null, List.of()));
        when(imageLoader.load(any())).thenReturn(Map.of());
        when(renderer.render(any())).thenThrow(new AppException(RecipeErrorCode.RECIPE_PDF_EXPORT_FAILED));
        assertThatThrownBy(() -> service.export(recipeId)).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(RecipeErrorCode.RECIPE_PDF_EXPORT_FAILED));
    }
}
