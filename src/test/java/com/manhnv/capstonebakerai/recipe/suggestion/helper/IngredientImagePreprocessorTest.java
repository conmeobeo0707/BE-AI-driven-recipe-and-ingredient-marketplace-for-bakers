package com.manhnv.capstonebakerai.recipe.suggestion.helper;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.suggestion.exception.IngredientImageErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cases for IngredientImagePreprocessor.toDataUrl (validate, downscale and re-encode the uploaded photo).
 * Images are generated in memory; huge dimensions use a PNG that only contains its header.
 * UTCID numbers match sheet "PrepareIngredientImage" in Report5_Unit Test.
 */
public class IngredientImagePreprocessorTest {

    private static final int MAX_FILE_SIZE = 5 * 1024 * 1024;
    private static final String DATA_URL_PREFIX = "data:image/jpeg;base64,";

    private final IngredientImagePreprocessor preprocessor = new IngredientImagePreprocessor();

    // ---------- image builders ----------

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, output)).as("encoder for " + format).isTrue();
        return output.toByteArray();
    }

    private static byte[] solidImage(int width, int height, String format) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(200, 120, 40));
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return encode(image, format);
    }

    /** A PNG made only of the signature and an IHDR chunk declaring the given size (no pixel data). */
    private static byte[] pngHeaderOnly(int width, int height) {
        ByteBuffer ihdr = ByteBuffer.allocate(17);
        ihdr.put("IHDR".getBytes(StandardCharsets.US_ASCII)).putInt(width).putInt(height)
                .put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        CRC32 crc = new CRC32();
        crc.update(ihdr.array());
        ByteBuffer png = ByteBuffer.allocate(8 + 4 + 17 + 4);
        png.put(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})
                .putInt(13).put(ihdr.array()).putInt((int) crc.getValue());
        return png.array();
    }

    private static MockMultipartFile file(byte[] content, String contentType) {
        return new MockMultipartFile("file", "ingredients", contentType, content);
    }

    // ---------- result helpers ----------

    private static byte[] decodeDataUrl(String dataUrl) {
        assertThat(dataUrl).startsWith(DATA_URL_PREFIX);
        return Base64.getDecoder().decode(dataUrl.substring(DATA_URL_PREFIX.length()));
    }

    private static String formatOf(byte[] bytes) throws Exception {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            return readers.next().getFormatName().toLowerCase();
        }
    }

    private static BufferedImage decodeImage(String dataUrl) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(decodeDataUrl(dataUrl)));
    }

    private static void assertImageError(ThrowingCallable call, IngredientImageErrorCode errorCode) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(errorCode);
    }

    // UTCID01
    @Test
    void toDataUrl_smallPng_shouldBecomeJpegDataUrlWithSameSize() throws Exception {
        String dataUrl = preprocessor.toDataUrl(file(solidImage(200, 100, "png"), "image/png"));

        assertThat(formatOf(decodeDataUrl(dataUrl))).isEqualTo("jpeg");
        BufferedImage result = decodeImage(dataUrl);
        assertThat(result.getWidth()).isEqualTo(200);
        assertThat(result.getHeight()).isEqualTo(100);
    }

    // UTCID02
    @Test
    void toDataUrl_largeJpeg_shouldBeDownscaledTo1536OnLongestSide() throws Exception {
        BufferedImage result = decodeImage(preprocessor.toDataUrl(file(solidImage(3000, 1500, "jpeg"), "image/jpeg")));

        assertThat(result.getWidth()).isEqualTo(1536);
        assertThat(result.getHeight()).isEqualTo(768);
    }

    // UTCID03
    @Test
    void toDataUrl_longestSideExactly1536_shouldKeepSize() throws Exception {
        BufferedImage result = decodeImage(preprocessor.toDataUrl(file(solidImage(1536, 1000, "png"), "image/png")));

        assertThat(result.getWidth()).isEqualTo(1536);
        assertThat(result.getHeight()).isEqualTo(1000);
    }

    // UTCID04
    @Test
    void toDataUrl_transparentPng_shouldGetWhiteBackground() throws Exception {
        BufferedImage transparent = new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB);

        BufferedImage result = decodeImage(preprocessor.toDataUrl(file(encode(transparent, "png"), "image/png")));

        Color corner = new Color(result.getRGB(0, 0));
        assertThat(corner.getRed()).isGreaterThan(245);
        assertThat(corner.getGreen()).isGreaterThan(245);
        assertThat(corner.getBlue()).isGreaterThan(245);
    }

    // UTCID05
    @Test
    void toDataUrl_fileOfExactly5Megabytes_shouldBeAccepted() throws Exception {
        byte[] padded = Arrays.copyOf(solidImage(100, 100, "png"), MAX_FILE_SIZE);   // bytes after IEND are ignored

        assertThat(preprocessor.toDataUrl(file(padded, "image/png"))).startsWith(DATA_URL_PREFIX);
    }

    // UTCID06
    @Test
    void toDataUrl_fileOf5MegabytesPlusOneByte_shouldThrowImageTooLarge() {
        assertImageError(() -> preprocessor.toDataUrl(file(new byte[MAX_FILE_SIZE + 1], "image/png")),
                IngredientImageErrorCode.IMAGE_TOO_LARGE);
    }

    // UTCID07
    @Test
    void toDataUrl_nullFile_shouldThrowImageRequired() {
        assertImageError(() -> preprocessor.toDataUrl(null), IngredientImageErrorCode.IMAGE_REQUIRED);
    }

    // UTCID08
    @Test
    void toDataUrl_emptyFile_shouldThrowImageRequired() {
        assertImageError(() -> preprocessor.toDataUrl(file(new byte[0], "image/png")),
                IngredientImageErrorCode.IMAGE_REQUIRED);
    }

    // UTCID09
    @Test
    void toDataUrl_gifDeclaredAsPng_shouldThrowUnsupportedType() throws Exception {
        assertImageError(() -> preprocessor.toDataUrl(file(solidImage(20, 20, "gif"), "image/png")),
                IngredientImageErrorCode.UNSUPPORTED_IMAGE_TYPE);
    }

    // UTCID10
    @Test
    void toDataUrl_textFile_shouldThrowUnsupportedType() {
        byte[] text = "this is not an image".getBytes(StandardCharsets.UTF_8);

        assertImageError(() -> preprocessor.toDataUrl(file(text, "image/jpeg")),
                IngredientImageErrorCode.UNSUPPORTED_IMAGE_TYPE);
    }

    // UTCID11
    @Test
    void toDataUrl_truncatedPng_shouldThrowInvalidImage() throws Exception {
        byte[] truncated = Arrays.copyOf(solidImage(100, 100, "png"), 20);

        assertImageError(() -> preprocessor.toDataUrl(file(truncated, "image/png")),
                IngredientImageErrorCode.INVALID_IMAGE);
    }

    // UTCID12
    @Test
    void toDataUrl_width10000_shouldBeAcceptedAndDownscaled() throws Exception {
        BufferedImage result = decodeImage(preprocessor.toDataUrl(file(solidImage(10_000, 1, "png"), "image/png")));

        assertThat(result.getWidth()).isEqualTo(1536);
        assertThat(result.getHeight()).isEqualTo(1);
    }

    // UTCID13
    @Test
    void toDataUrl_width10001_shouldThrowDimensionsTooLarge() {
        assertImageError(() -> preprocessor.toDataUrl(file(pngHeaderOnly(10_001, 1), "image/png")),
                IngredientImageErrorCode.IMAGE_DIMENSIONS_TOO_LARGE);
    }

    // UTCID14
    @Test
    void toDataUrl_moreThan16MillionPixels_shouldThrowDimensionsTooLarge() {
        // 4001 x 4000 = 16,004,000 pixels; both sides stay under 10,000.
        assertImageError(() -> preprocessor.toDataUrl(file(pngHeaderOnly(4001, 4000), "image/png")),
                IngredientImageErrorCode.IMAGE_DIMENSIONS_TOO_LARGE);
    }
}
