package com.manhnv.capstonebakerai.recipe.service.pdf;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Slf4j
@Component
public class RecipePdfRenderer {

    static final String FONT_FAMILY = "Be Vietnam Pro";
    private static final String TEMPLATE = "recipe";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter EXPORTED_AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final TemplateEngine templateEngine;
    private final String watermark;
    private final Clock clock;

    @Autowired
    public RecipePdfRenderer(@Value("${app.pdf.watermark:Baker AI}") String watermark) {
        this(watermark, Clock.systemUTC());
    }

    RecipePdfRenderer(String watermark, Clock clock) {
        this.watermark = watermark;
        this.clock = clock;
        this.templateEngine = buildTemplateEngine();
    }

    public byte[] render(RecipePdfModel model) {
        String html = renderHtml(model);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFont(() -> font("BeVietnamPro-Regular.ttf"), FONT_FAMILY, 400, FontStyle.NORMAL, true);
            builder.useFont(() -> font("BeVietnamPro-Bold.ttf"), FONT_FAMILY, 700, FontStyle.NORMAL, true);
            builder.withHtmlContent(html, null);
            builder.withProducer(watermark);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (Exception e) {
            log.error("Failed to render recipe PDF '{}'", model.title(), e);
            throw new AppException(RecipeErrorCode.RECIPE_PDF_EXPORT_FAILED);
        }
    }

    String renderHtml(RecipePdfModel model) {
        Context context = new Context(Locale.forLanguageTag("vi"));
        context.setVariable("recipe", model);
        context.setVariable("watermark", watermark);
        context.setVariable("fontFamily", FONT_FAMILY);
        context.setVariable("exportedAt", EXPORTED_AT.format(ZonedDateTime.now(clock).withZoneSameInstant(ZONE)));
        return templateEngine.process(TEMPLATE, context);
    }

    private static InputStream font(String fileName) {
        InputStream stream = RecipePdfRenderer.class.getResourceAsStream("/fonts/" + fileName);
        if (stream == null) {
            throw new IllegalStateException("Missing PDF font " + fileName);
        }
        return stream;
    }

    private static TemplateEngine buildTemplateEngine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/pdf/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.XML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setCacheable(true);
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }
}
