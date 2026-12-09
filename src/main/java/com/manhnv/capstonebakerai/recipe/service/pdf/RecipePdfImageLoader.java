package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RequiredArgsConstructor
public class RecipePdfImageLoader {

    static final int COVER_WIDTH = 720;
    static final int STEP_WIDTH = 480;

    private static final double ASPECT_RATIO = 4.0 / 3.0;
    private static final float JPEG_QUALITY = 0.82f;
    private static final long TOTAL_TIMEOUT_MILLIS = 20_000;

    private final R2StorageService storageService;

    public Map<String, String> load(Map<String, Integer> widthByUrl) {
        if (widthByUrl.isEmpty()) {
            return Map.of();
        }
        Map<String, String> dataUris = new HashMap<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Map<String, Future<Optional<String>>> futures = new LinkedHashMap<>();
            widthByUrl.forEach((url, width) -> futures.put(url, executor.submit(() -> loadOne(url, width))));
            long deadline = System.currentTimeMillis() + TOTAL_TIMEOUT_MILLIS;
            futures.forEach((url, future) -> collect(url, future, deadline).ifPresent(uri -> dataUris.put(url, uri)));
            executor.shutdownNow();
        }
        return dataUris;
    }

    private Optional<String> collect(String url, Future<Optional<String>> future, long deadline) {
        try {
            return future.get(Math.max(0, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("Timed out loading recipe PDF image {}", url);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Could not load recipe PDF image {}: {}", url, e.getMessage());
        }
        return Optional.empty();
    }

    private Optional<String> loadOne(String url, int width) throws IOException {
        Optional<String> objectKey = storageService.publicObjectKey(url);
        if (objectKey.isEmpty()) {
            log.warn("Skipping recipe PDF image outside public storage: {}", url);
            return Optional.empty();
        }
        byte[] raw = storageService.download(R2BucketType.PUBLIC, objectKey.get());
        return toJpegDataUri(raw, width);
    }

    static Optional<String> toJpegDataUri(byte[] raw, int width) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(raw));
        if (source == null) {
            return Optional.empty();
        }
        byte[] jpeg = encodeJpeg(cropAndScale(source, width));
        return Optional.of("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg));
    }

    static BufferedImage cropAndScale(BufferedImage source, int maxWidth) {
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        int cropWidth = sourceWidth;
        int cropHeight = (int) Math.round(sourceWidth / ASPECT_RATIO);
        if (cropHeight > sourceHeight) {
            cropHeight = sourceHeight;
            cropWidth = (int) Math.round(sourceHeight * ASPECT_RATIO);
        }
        int cropX = (sourceWidth - cropWidth) / 2;
        int cropY = (sourceHeight - cropHeight) / 2;

        int targetWidth = Math.min(maxWidth, cropWidth);
        int targetHeight = Math.max(1, (int) Math.round(targetWidth / ASPECT_RATIO));

        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight,
                    cropX, cropY, cropX + cropWidth, cropY + cropHeight, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] encodeJpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(JPEG_QUALITY);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream imageOut = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(imageOut);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
