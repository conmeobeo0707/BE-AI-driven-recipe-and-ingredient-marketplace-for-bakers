package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipePdfRendererTest {

    private final RecipePdfRenderer renderer = new RecipePdfRenderer("Baker AI",
            Clock.fixed(Instant.parse("2026-12-02T03:00:00Z"), ZoneOffset.UTC));

    @Test
    void render_vietnameseRecipeWithImages_shouldProducePdf() throws IOException {
        RecipePdfModel model = RecipePdfDataLoader.toModel(RecipePdfTestData.recipe(RecipeStatus.PUBLISHED));
        Map<String, String> dataUris = new HashMap<>();
        dataUris.put(model.coverImage(), dataUri(new Color(0xF5, 0x9E, 0x0B), RecipePdfImageLoader.COVER_WIDTH));
        model.stepImageUrls().forEach(url -> dataUris.put(url,
                dataUri(new Color(0x60, 0xA5, 0xFA - dataUris.size() * 40), RecipePdfImageLoader.STEP_WIDTH)));

        byte[] pdf = renderer.render(model.resolveImages(dataUris));
        writeIfRequested(pdf);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Bánh bông lan trứng muối"), text);
            assertTrue(text.contains("Nguyên liệu"), text);
            assertTrue(text.contains("Bột mì số 8"), text);
            assertTrue(text.contains("Đặt khay nước bên dưới để mặt bánh không nứt."), text);
            assertTrue(text.contains("1 giờ 15 phút"), text);
            assertTrue(text.contains("02/12/2026 10:00"), text);
            assertEquals(3, countImages(document));
            assertTrue(usesOnlyEmbeddedBeVietnamPro(document));
        }
    }

    @Test
    void render_recipeWithoutOptionalData_shouldProducePdf() throws IOException {
        RecipePdfModel model = new RecipePdfModel("Công thức trống", null, null, null, null,
                java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of());

        byte[] pdf = renderer.render(model);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Công thức trống"));
            assertTrue(text.contains("Chưa có nguyên liệu."));
            assertTrue(text.contains("Chưa có bước thực hiện."));
            assertFalse(text.contains("Dụng cụ"));
        }
    }

    @Test
    void renderHtml_userContentWithHtml_shouldEscapeIt() {
        RecipePdfModel model = new RecipePdfModel("<script>alert(1)</script> & co", null, null, null, null,
                java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of());

        String html = renderer.renderHtml(model);

        assertFalse(html.contains("<script>"));
        assertTrue(html.contains("&lt;script&gt;"));
    }

    private static int countImages(PDDocument document) throws IOException {
        int count = 0;
        for (PDPage page : document.getPages()) {
            for (COSName name : page.getResources().getXObjectNames()) {
                if (page.getResources().getXObject(name) instanceof PDImageXObject) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean usesOnlyEmbeddedBeVietnamPro(PDDocument document) throws IOException {
        for (PDPage page : document.getPages()) {
            for (COSName name : page.getResources().getFontNames()) {
                PDFont font = page.getResources().getFont(name);
                if (!font.isEmbedded() || !font.getName().contains("BeVietnamPro")) {
                    return false;
                }
            }
        }
        return true;
    }

    private static String dataUri(Color color, int width) {
        BufferedImage image = new BufferedImage(width * 2, width * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.dispose();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return RecipePdfImageLoader.toJpegDataUri(out.toByteArray(), width).orElseThrow();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void writeIfRequested(byte[] pdf) throws IOException {
        String target = System.getProperty("recipe.pdf.out");
        if (target != null && !target.isBlank()) {
            Files.write(Path.of(target), pdf);
        }
    }
}
