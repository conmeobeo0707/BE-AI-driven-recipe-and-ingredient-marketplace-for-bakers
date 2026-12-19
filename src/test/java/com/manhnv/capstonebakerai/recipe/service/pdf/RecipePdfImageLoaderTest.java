package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipePdfImageLoaderTest {

    @Test
    void cropAndScale_portraitImage_shouldCropToFourByThreeAndLimitWidth() {
        BufferedImage portrait = new BufferedImage(1000, 2000, BufferedImage.TYPE_INT_ARGB);

        BufferedImage result = RecipePdfImageLoader.cropAndScale(portrait, 480);

        assertEquals(480, result.getWidth());
        assertEquals(360, result.getHeight());
    }

    @Test
    void cropAndScale_smallImage_shouldNotUpscale() {
        BufferedImage small = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);

        BufferedImage result = RecipePdfImageLoader.cropAndScale(small, 720);

        assertEquals(133, result.getWidth());
        assertEquals(100, result.getHeight());
    }

    @Test
    void load_mixedUrls_shouldLoadOnlyPublicStorageImagesAndSkipBrokenOnes() throws IOException {
        R2StorageService storage = mock(R2StorageService.class);
        when(storage.publicObjectKey("https://cdn.test/a.png")).thenReturn(Optional.of("a.png"));
        when(storage.publicObjectKey("https://cdn.test/broken.png")).thenReturn(Optional.of("broken.png"));
        when(storage.publicObjectKey("https://evil.test/x.png")).thenReturn(Optional.empty());
        when(storage.download(R2BucketType.PUBLIC, "a.png")).thenReturn(png(800, 600));
        when(storage.download(R2BucketType.PUBLIC, "broken.png")).thenReturn(new byte[]{1, 2, 3});

        Map<String, Integer> widths = new LinkedHashMap<>();
        widths.put("https://cdn.test/a.png", 480);
        widths.put("https://cdn.test/broken.png", 480);
        widths.put("https://evil.test/x.png", 480);

        Map<String, String> result = new RecipePdfImageLoader(storage).load(widths);

        assertEquals(1, result.size());
        String dataUri = result.get("https://cdn.test/a.png");
        assertTrue(dataUri.startsWith("data:image/jpeg;base64,"));
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(
                Base64.getDecoder().decode(dataUri.substring("data:image/jpeg;base64,".length()))));
        assertEquals(480, decoded.getWidth());
        verify(storage, never()).download(eq(R2BucketType.PRIVATE), anyString());
    }

    private static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }
}
