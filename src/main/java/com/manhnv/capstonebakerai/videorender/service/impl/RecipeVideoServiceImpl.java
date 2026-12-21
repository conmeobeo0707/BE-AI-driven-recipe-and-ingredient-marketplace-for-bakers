package com.manhnv.capstonebakerai.videorender.service.impl;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.security.SecurityUtils;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.videorender.config.VideoClipProperties;
import com.manhnv.capstonebakerai.videorender.composer.DishLook;
import com.manhnv.capstonebakerai.videorender.composer.VideoActionCatalog;
import com.manhnv.capstonebakerai.videorender.event.ShotstackRenderVerifiedEvent;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.notification.enums.NotificationRefType;
import com.manhnv.capstonebakerai.notification.service.NotificationService;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.dto.request.CreateRecipeVideoRequest;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.videorender.enums.VideoRenderFailureCode;
import com.manhnv.capstonebakerai.videorender.exception.VideoRenderErrorCode;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.mapper.RecipeVideoRenderMapper;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.recipe.helper.RecipeMediaHelper;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;
import com.manhnv.capstonebakerai.videorender.service.VideoCosts;
import com.manhnv.capstonebakerai.videorender.service.VideoMusic;
import com.manhnv.capstonebakerai.videorender.service.VideoNarrator;
import com.manhnv.capstonebakerai.videorender.service.VideoRenderJobDispatcher;
import com.manhnv.capstonebakerai.videorender.service.VideoStoppedException;
import org.springframework.transaction.annotation.Transactional;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.service.RecipeVideoService;
import com.manhnv.capstonebakerai.videorender.composer.SpeechText;
import com.manhnv.capstonebakerai.videorender.composer.VideoDesign;
import com.manhnv.capstonebakerai.videorender.composer.VideoArt;
import com.manhnv.capstonebakerai.videorender.composer.VideoPhotoEmbedder;
import com.manhnv.capstonebakerai.videorender.composer.VideoScript;
import com.manhnv.capstonebakerai.videorender.composer.VideoScriptWriter;
import com.manhnv.capstonebakerai.videorender.composer.VideoSlides;
import com.manhnv.capstonebakerai.videorender.composer.VideoSubtitles;
import com.manhnv.capstonebakerai.videorender.composer.VideoTheme;
import com.manhnv.capstonebakerai.videorender.composer.VideoThemeSelector;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecipeVideoServiceImpl implements RecipeVideoService {
    private static final String PLANNING = "PLANNING";
    private static final String PROCESSING = "PROCESSING";
    private static final String GENERATING_CLIPS = "GENERATING_CLIPS";
    private static final String DONE = "DONE";
    private static final String FAILED = "FAILED";
    private static final List<String> ACTIVE = List.of(PLANNING, GENERATING_CLIPS, PROCESSING);
    /** Planning takes a minute or two; past this it was lost (e.g. the server restarted). */
    private static final Duration STALLED_PLANNING = Duration.ofMinutes(20);
    private static final int ROWS_PER_SLIDE = 14;
    private static final Pattern TEMPERATURE = Pattern.compile("(\\d{2,3})\\s*(?:°|độ)\\s*C", Pattern.CASE_INSENSITIVE);
    private static final int MAX_NARRATION_CHARS = 2500;
    /** A step's narration is kept to about 15 seconds; its ingredients and tools are only shown, not read. */
    private static final int MAX_STEP_NARRATION_CHARS = 200;
    /** Template lines shorter than this (~3 seconds) would cut between clips too fast. */
    private static final int MIN_SEGMENT_CHARS = 40;
    /** Segments of all steps together that fit in a video under 4 minutes (a step always keeps one). */
    private static final int MAX_STEP_SEGMENTS = 24;
    /** Every action of a step stays on screen at least this long, also when its line is read faster. */
    private static final double MIN_ACTION_SECONDS = 3;
    /** A gap this small is closed by slowing the last clip a little more, not by one more clip. */
    private static final double MAX_STRETCH_SECONDS = 0.5;
    /** Only the intro slide shows real photos; step slides show an AI action clip or their SVG illustration. */
    private static final int MAX_INTRO_PHOTOS = 3;
    private static final double NARRATION_CHARS_PER_SECOND = 14.0;
    private static final double MIN_PHOTO_SECONDS = 3.0;
    /** Silence after each voice segment, so the voice never runs into the next part. */
    private static final double SPEECH_PAUSE_SECONDS = 0.8;
    /** The same for a voice already generated and measured. */
    private static final double MEASURED_PAUSE_SECONDS = 0.5;
    /** Longest video once the voices are measured: under 4 minutes, with less margin than for an estimate. */
    private static final double MAX_MEASURED_SECONDS = 230;
    /** Anything shown for less than this would flash by. */
    private static final double MIN_SHOT_SECONDS = 2;
    /** Longest a single part may be asked to stay on screen. */
    private static final double MAX_SEGMENT_SECONDS = 30;

    private final ShotstackService shotstackService;
    private final RecipeVideoRenderRepository renderRepository;
    private final RecipeRepository recipeRepository;
    private final MediaRepository mediaRepository;
    private final R2StorageService storageService;
    private final RecipeMediaHelper mediaHelper;
    private final PlatformTransactionManager transactionManager;
    private final VideoThemeSelector themeSelector;
    private final VideoSlides slides;
    private final VideoPhotoEmbedder photoEmbedder;
    private final NotificationService notificationService;
    private final VideoClipLibrary clipLibrary;
    private final VideoClipProperties clipProperties;
    private final ObjectMapper objectMapper;
    private final VideoScriptWriter scriptWriter;
    private final VideoRenderJobDispatcher jobDispatcher;
    private final VideoNarrator narrator;
    private final VideoCosts costs;
    private final VideoMusic music;

    /** A render still PROCESSING this long after it was sent to Shotstack is given up on (FAILED). */
    @Value("${app.shotstack.processing-timeout-minutes:30}")
    private long processingTimeoutMinutes = 30;

    @Value("${app.shotstack.subtitles-enabled:true}")
    private boolean subtitlesEnabled;

    @Value("${app.shotstack.subtitle-font-url}")
    private String subtitleFontUrl;

    /**
     * The library clip of one action of a step: action code, its prompt, camera-angle variant, the seconds to
     * generate it for (from the time it is on screen; null: the configured default) and how many angles of it are
     * needed to fill that time (null: only its own).
     */
    public record ClipRef(String code, String prompt, int variant, Integer seconds, Integer angles) {
        ClipRef sized(Integer seconds, Integer angles) {
            return new ClipRef(code, prompt, variant, seconds, angles);
        }
    }

    /** Per-step part of the stored video plan: SVG icon and its actions' clips in order (empty: slide). */
    public record StepPlan(String icon, List<ClipRef> clips) { }

    /**
     * One narrated part of the video: what is said, how long it stays on screen, and its voice file with the
     * measured length (null and 0 when Shotstack still has to read it while rendering).
     */
    public record Segment(String text, double seconds, String voiceUrl, double voiceSeconds) { }

    /**
     * Design chosen when the video was requested, stored as JSON on the render so a render that waits for its
     * clips reuses the same look and voice-over; {@code script} is null when the template narration is used.
     * {@code segments} are those of every scene in order, null until the voices were made.
     */
    public record VideoPlan(VideoTheme theme, List<StepPlan> steps, VideoScript script, List<Segment> segments) { }

    @Override
    public RecipeVideoRenderResponse createVideo(CreateRecipeVideoRequest request) {
        UUID recipeId = request.getRecipeId();
        // The recipe row is locked while checking and saving, so a double click can't start two paid videos.
        RecipeVideoRender render = new TransactionTemplate(transactionManager).execute(tx -> {
            Recipe recipe = recipeRepository.findByIdForUpdate(recipeId)
                    .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
            requireOwnerOrAdmin(recipe);
            if (renderRepository.existsByRecipeIdAndStatusIn(recipeId, ACTIVE)) {
                throw new AppException(VideoRenderErrorCode.VIDEO_RENDER_IN_PROGRESS);
            }
            return renderRepository.save(RecipeVideoRender.builder()
                    .recipeId(recipeId).userId(SecurityUtils.getCurrentUserId())
                    .renderId(RecipeVideoRenderMapper.PENDING_RENDER_PREFIX + UUID.randomUUID())
                    .status(PLANNING).build());
        });

        UUID renderEntityId = render.getId();
        try {
            jobDispatcher.dispatch(() -> planRender(renderEntityId));
        } catch (TaskRejectedException e) {
            renderRepository.failPlanning(renderEntityId, VideoRenderFailureCode.RENDER_QUEUE_FULL.name(),
                    "Too many videos are being prepared", Instant.now());
            throw new AppException(VideoRenderErrorCode.VIDEO_RENDER_BUSY);
        }
        return RecipeVideoRenderMapper.toDTO(render);
    }

    @Override
    public void planRender(UUID renderEntityId) {
        RecipeVideoRender render = renderRepository.findById(renderEntityId).orElse(null);
        if (render == null || !PLANNING.equals(render.getStatus())) return;
        try {
            RecipeSnapshot recipe = readSnapshot(render.getRecipeId());
            VideoDesign design = themeSelector.select(render.getRecipeId(), recipe.title(), recipe.category(),
                    recipe.description(), recipe.steps().stream().map(StepSnapshot::instruction).toList(),
                    clipLibrary.enabled() ? clipLibrary.knownActions() : Map.of(),
                    clipLibrary.enabled() ? clipLibrary.knownDishes() : Map.of());
            if (clipLibrary.enabled()) clipLibrary.rememberDish(design.dish());
            VideoPlan plan = withScript(recipe, plan(recipe, design));

            // Cancelled meanwhile: don't start voices or clips that cost money.
            if (!renderRepository.existsByIdAndStatus(renderEntityId, PLANNING)) return;
            VideoCosts.Payer payer = new VideoCosts.Payer(render.getId(), render.getRecipeId(), recipe.title(), render.getUserId());
            plan = withVoices(recipe, plan, payer);
            if (!renderRepository.existsByIdAndStatus(renderEntityId, PLANNING)) return;
            List<VideoClipLibrary.ClipNeed> needs = clipNeeds(plan);
            if (!needs.isEmpty()) clipLibrary.request(needs, payer);

            // Only the poller sends renders to Shotstack, so a render can't be sent (and paid) twice.
            if (renderRepository.finishPlanning(renderEntityId, toJson(plan)) == 0) {
                log.info("Recipe video render {} was cancelled while it was being planned", renderEntityId);
            }
        } catch (RuntimeException e) {
            log.error("Could not plan recipe video render {}", renderEntityId, e);
            VideoStoppedException stopped = e instanceof VideoStoppedException x ? x : null;
            failPlanning(render, failureCode(e), errorText(e), stopped == null ? null : stopped.getReason());
        }
    }

    @Override
    public void failStalledPlanning() {
        for (RecipeVideoRender render : renderRepository.findAllByStatusAndCreatedAtBefore(
                PLANNING, Instant.now().minus(STALLED_PLANNING))) {
            failPlanning(render, VideoRenderFailureCode.RENDER_INTERRUPTED, "Planning was interrupted", null);
        }
    }

    @Override
    public void failStalledProcessing() {
        Instant now = Instant.now();
        renderRepository.startUntimedProcessing(now);
        for (RecipeVideoRender render : renderRepository.findAllByStatusAndProcessingStartedAtBefore(
                PROCESSING, now.minus(Duration.ofMinutes(processingTimeoutMinutes)))) {
            String error = "Shotstack render " + render.getRenderId() + " was not finished after "
                    + processingTimeoutMinutes + " minutes";
            if (renderRepository.failProcessing(render.getId(), VideoRenderFailureCode.RENDER_FAILED.name(),
                    error, now) > 0) {
                log.warn("Recipe video render {} failed: {}", render.getId(), error);
                notifyRender(render, false);
            }
        }
    }

    /** Does nothing when the render was cancelled or finished planning meanwhile. */
    private void failPlanning(RecipeVideoRender render, VideoRenderFailureCode code, String error, String advice) {
        if (renderRepository.failPlanning(render.getId(), code.name(), error, Instant.now()) > 0) {
            notifyRender(render, false, advice);
        }
    }

    private static VideoRenderFailureCode failureCode(RuntimeException e) {
        return e instanceof VideoStoppedException stopped && stopped.getFailureCode() != null
                ? stopped.getFailureCode() : VideoRenderFailureCode.RENDER_FAILED;
    }

    private static String errorText(RuntimeException e) {
        return truncate(e instanceof ResponseStatusException rse && rse.getReason() != null
                ? rse.getReason() : String.valueOf(e.getMessage()), 2000);
    }

    @Override
    public void continueRender(UUID renderEntityId) {
        RecipeVideoRender render = renderRepository.findById(renderEntityId).orElse(null);
        if (render == null || !GENERATING_CLIPS.equals(render.getStatus())) return;

        VideoPlan plan = fromJson(render.getDesignJson());
        boolean waitedTooLong = render.getCreatedAt() != null && render.getCreatedAt()
                .isBefore(Instant.now().minus(Duration.ofMinutes(clipProperties.getRenderWaitMinutes())));
        if (plan != null && !waitedTooLong && !clipLibrary.settled(clipNeeds(plan))) return;

        String renderId;
        try {
            RecipeSnapshot recipe = readSnapshot(render.getRecipeId());
            if (plan == null) {
                plan = withScript(recipe, plan(recipe, themeSelector.select(render.getRecipeId(), recipe.title(),
                        recipe.category(), recipe.description(),
                        recipe.steps().stream().map(StepSnapshot::instruction).toList(), Map.of(), Map.of())));
            }
            renderId = shotstackService.createRender(buildEdit(render.getRecipeId(), buildScenes(recipe, plan)));
        } catch (RuntimeException e) {
            log.error("Could not start recipe video render {}", render.getId(), e);
            render.setStatus(FAILED);
            render.setErrorCode(failureCode(e).name());
            render.setErrorMessage(errorText(e));
            render.setCompletedAt(Instant.now());
            renderRepository.save(render);
            notifyRender(render, false);
            return;
        }

        RecipeVideoRender current = renderRepository.findById(renderEntityId).orElse(render);
        if (!GENERATING_CLIPS.equals(current.getStatus())) {
            log.info("Recipe video render {} was cancelled while it was being sent to Shotstack ({})", renderEntityId, renderId);
            return;
        }
        current.setRenderId(renderId);
        current.setStatus(PROCESSING);
        current.setProcessingStartedAt(Instant.now());
        renderRepository.save(current);
    }

    @Override
    public RecipeVideoRenderResponse getLatestRender(UUID recipeId) {
        return renderRepository.findFirstByRecipeIdOrderByCreatedAtDesc(recipeId)
                .map(render -> RecipeVideoRenderMapper.toDTO(render, clipProgress(render)))
                .orElseThrow(() -> new AppException(VideoRenderErrorCode.VIDEO_RENDER_NOT_FOUND));
    }

    /** Clips made so far for a video waiting for them; null in any other status. */
    private VideoClipLibrary.Progress clipProgress(RecipeVideoRender render) {
        VideoPlan plan = GENERATING_CLIPS.equals(render.getStatus()) ? fromJson(render.getDesignJson()) : null;
        return plan == null ? null : clipLibrary.progress(clipNeeds(plan));
    }

    @Override
    @Transactional
    public RecipeVideoRenderResponse cancelProcessingRender(UUID recipeId) {
        Recipe entity = recipeRepository.findById(recipeId)
                .orElseThrow(() -> new AppException(RecipeErrorCode.RECIPE_NOT_FOUND));
        requireOwnerOrAdmin(entity);

        RecipeVideoRender render = renderRepository.findFirstByRecipeIdAndStatusIn(recipeId, ACTIVE)
                .orElseThrow(() -> new AppException(VideoRenderErrorCode.VIDEO_RENDER_NOT_FOUND));

        render.setStatus(FAILED);
        render.setErrorCode(VideoRenderFailureCode.CANCELLED_BY_USER.name());
        render.setErrorMessage("Cancelled by user");
        render.setCompletedAt(Instant.now());
        renderRepository.save(render);
        // If Shotstack's webhook for this render still arrives later, handleRenderResult's own
        // `if (!PROCESSING.equals(render.getStatus())) return;` guard makes it a no-op.
        return RecipeVideoRenderMapper.toDTO(render);
    }

    @Override
    @EventListener
    public void handleRenderResult(ShotstackRenderVerifiedEvent result) {
        RecipeVideoRender render = renderRepository.findByRenderId(result.renderId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Render not found"));
        String status = result.status() == null ? "" : result.status();
        // Before the check below: a render cancelled after it was sent is charged all the same.
        if (status.equalsIgnoreCase("done")) costs.recordRender(render, result.billedSeconds());
        if (!PROCESSING.equals(render.getStatus())) {
            return;
        }

        if (status.equalsIgnoreCase("failed")) {
            render.setStatus(FAILED);
            render.setErrorCode(VideoRenderFailureCode.RENDER_FAILED.name());
            render.setErrorMessage(truncate(result.errorMessage(), 2000));
            render.setCompletedAt(Instant.now());
            renderRepository.save(render);
            notifyRender(render, false);
            return;
        }
        if (!status.equalsIgnoreCase("done") || result.videoUrl() == null) {
            return;
        }

        byte[] video = shotstackService.downloadOutput(result.videoUrl());
        String key = "media/videos/" + UUID.randomUUID() + ".mp4";
        storageService.upload(R2BucketType.PUBLIC, key, video, "video/mp4");
        String storedUrl = storageService.publicUrl(key);

        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(tx -> attachVideo(render.getId(), storedUrl));
        } catch (RuntimeException e) {
            try {
                storageService.delete(R2BucketType.PUBLIC, key);
            } catch (RuntimeException cleanupError) {
                log.error("Failed to clean up rendered video {} from R2", key, cleanupError);
            }
            throw e;
        }
        notifyRender(render, true);
    }

    /** Best-effort, called only on the transition to DONE/FAILED, so it fires once per render. */
    private void notifyRender(RecipeVideoRender render, boolean success) {
        notifyRender(render, success, null);
    }

    /** @param advice why it failed and what to do, in Vietnamese; null: just try again */
    private void notifyRender(RecipeVideoRender render, boolean success, String advice) {
        if (render.getUserId() == null) return;
        try {
            String name = recipeRepository.findById(render.getRecipeId())
                    .map(Recipe::getTitle).filter(t -> !t.isBlank()).orElse("Công thức");
            if (success) {
                notificationService.create(render.getUserId(), "Video AI đã sẵn sàng",
                        "Video của công thức \"" + name + "\" đã được tạo xong.",
                        NotificationRefType.RECIPE_VIDEO, render.getRecipeId());
            } else {
                notificationService.create(render.getUserId(), "Tạo video AI thất bại",
                        "Không thể tạo video cho công thức \"" + name + "\". "
                                + (advice == null ? "Vui lòng thử lại." : advice),
                        NotificationRefType.RECIPE_VIDEO, render.getRecipeId());
            }
        } catch (RuntimeException e) {
            log.error("Failed to send video notification for render {}", render.getRenderId(), e);
        }
    }

    private void attachVideo(UUID renderEntityId, String storedUrl) {
        RecipeVideoRender render = renderRepository.findById(renderEntityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Render not found"));
        if (!PROCESSING.equals(render.getStatus())) {
            throw new IllegalStateException("Render " + render.getRenderId() + " was already completed");
        }
        Recipe recipe = recipeRepository.findById(render.getRecipeId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Recipe not found"));

        Media previous = recipe.getMedia();
        Media video = mediaRepository.save(Media.builder()
                .type(MediaType.VIDEO)
                .status(MediaStatus.ATTACHED)
                .url(storedUrl)
                .build());
        recipe.setMedia(video);
        recipeRepository.save(recipe);

        if (previous != null) {
            mediaHelper.detachMedia(List.of(previous));
            mediaRepository.save(previous);
            mediaHelper.deleteMediaAfterCommit(List.of(previous.getId()));
        }

        render.setStatus(DONE);
        render.setVideoUrl(storedUrl);
        render.setCompletedAt(Instant.now());
        renderRepository.save(render);
    }

    private void requireOwnerOrAdmin(Recipe recipe) {
        UUID currentUserId = SecurityUtils.getCurrentUserId();
        boolean owner = recipe.getUser() != null && Objects.equals(recipe.getUser().getUserId(), currentUserId);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!owner && !admin) {
            throw new AppException(VideoRenderErrorCode.VIDEO_RENDER_ACCESS_DENIED);
        }
    }

    private RecipeSnapshot readSnapshot(UUID recipeId) {
        TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);
        return readOnly.execute(status -> {
            Recipe entity = recipeRepository.findById(recipeId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Recipe not found"));
            return snapshot(entity);
        });
    }

    private RecipeSnapshot snapshot(Recipe recipe) {
        List<VideoSlides.Row> ingredients = nullToEmpty(recipe.getIngredients()).stream()
                .filter(link -> displayName(link) != null)
                .map(link -> new VideoSlides.Row(displayName(link),
                        amount(link.getQuantity(), unitName(link)).trim()))
                .toList();
        List<VideoSlides.Row> tools = nullToEmpty(recipe.getTools()).stream()
                .filter(link -> displayName(link) != null)
                .map(link -> new VideoSlides.Row(displayName(link),
                        link.getQuantity() == null ? "" : "×" + link.getQuantity().stripTrailingZeros().toPlainString()))
                .toList();
        List<StepSnapshot> steps = nullToEmpty(recipe.getSteps()).stream()
                .sorted(Comparator.comparing(RecipeStep::getStepNumber, Comparator.nullsLast(Integer::compareTo)))
                .map(step -> {
                    List<String> stepIngredients = nullToEmpty(step.getIngredients()).stream()
                            .filter(link -> displayName(link.getRecipeIngredient()) != null)
                            .map(link -> (displayName(link.getRecipeIngredient()) + " "
                                    + amount(link.getQuantity(), unitName(link.getRecipeIngredient()))).trim())
                            .toList();
                    List<String> stepTools = nullToEmpty(step.getTools()).stream()
                            .map(link -> displayName(link.getRecipeTool()))
                            .filter(java.util.Objects::nonNull)
                            .toList();
                    return new StepSnapshot(step.getRecipeStepType(), step.getDurationMinutes(),
                            blankToDefault(step.getInstruction(), ""), blankToDefault(step.getNotes(), ""),
                            stepIngredients, stepTools);
                })
                .toList();

        List<String> recipePhotos = photoUrls(nullToEmpty(recipe.getImages()).stream()
                .sorted(Comparator.comparing(RecipeImage::getSortOrder, Comparator.nullsLast(Integer::compareTo)))
                .map(RecipeImage::getMedia));

        return new RecipeSnapshot(blankToDefault(recipe.getTitle(), "Công thức"),
                recipe.getRecipeCategory() == null ? null : recipe.getRecipeCategory().getName(),
                blankToDefault(recipe.getDescription(), ""), recipe.getPrepTimeMinutes(), recipe.getCookTimeMinutes(),
                recipe.getServings(), recipe.getDifficulty(), ingredients, tools, steps, recipePhotos);
    }

    private static List<String> photoUrls(Stream<Media> media) {
        return media
                .filter(Objects::nonNull)
                .filter(m -> m.getType() == MediaType.IMAGE && m.getStatus() == MediaStatus.ATTACHED)
                .map(Media::getUrl)
                .filter(url -> url != null && !url.isBlank())
                .map(String::trim)
                .limit(MAX_INTRO_PHOTOS)
                .toList();
    }

    /** The intro's photos share its seconds. */
    private static double photoSeconds(double sceneSeconds, int photoCount) {
        if (photoCount <= 1) return 0;
        return Math.max(MIN_PHOTO_SECONDS, sceneSeconds / photoCount);
    }

    // ---------------------------------------------------------------- video plan

    /** Every action of a step gets a clip, in order; {@link #lineActions} says under which line each is shown. */
    private VideoPlan plan(RecipeSnapshot recipe, VideoDesign design) {
        List<StepPlan> steps = new ArrayList<>();
        List<String> icons = design.stepIcons() == null ? List.of() : design.stepIcons();
        List<List<VideoDesign.StepAction>> actions = design.stepActions() == null ? List.of() : design.stepActions();
        for (int i = 0; i < recipe.steps().size(); i++) {
            String icon = i < icons.size() && icons.get(i) != null ? icons.get(i) : "bowl";
            List<ClipRef> clips = !clipLibrary.enabled() || i >= actions.size() || actions.get(i) == null
                    ? List.of() : actions.get(i).stream()
                    .filter(a -> a != null && a.code() != null && a.prompt() != null)
                    .map(a -> new ClipRef(a.code(), a.prompt(), 0, null, null)).toList();
            steps.add(new StepPlan(icon, clips));
        }
        return new VideoPlan(design.theme(), steps, null, null);
    }

    /** Narration lines of every step: one per action, fewer in the fullest steps when the video has too many. */
    private static List<Integer> lineCounts(RecipeSnapshot recipe, VideoPlan plan) {
        List<Integer> counts = new ArrayList<>();
        for (int i = 0; i < recipe.steps().size(); i++) counts.add(Math.max(1, stepClips(plan, i).size()));
        return limitSegments(counts, MAX_STEP_SEGMENTS);
    }

    /**
     * Which of a step's actions each of its lines shows. With fewer lines than actions, neighbouring actions
     * share a line (and split its time), so no action is ever left out.
     */
    static List<List<Integer>> lineActions(int actions, int lines) {
        List<List<Integer>> out = new ArrayList<>();
        for (int line = 0; line < lines; line++) out.add(new ArrayList<>());
        for (int action = 0; action < actions; action++) {
            out.get(lines >= actions ? action : action * lines / actions).add(action);
        }
        return out;
    }

    /** Takes segments from the steps that have the most until {@code max} are left; every step keeps at least one. */
    static List<Integer> limitSegments(List<Integer> counts, int max) {
        List<Integer> out = new ArrayList<>(counts);
        int total = out.stream().mapToInt(Integer::intValue).sum();
        while (total > max) {
            int most = out.indexOf(Collections.max(out));
            if (out.get(most) <= 1) break;
            out.set(most, out.get(most) - 1);
            total--;
        }
        return out;
    }

    /** Asks the LLM for the voice-over: the lines of each step and what is on screen during each. */
    private VideoPlan withScript(RecipeSnapshot recipe, VideoPlan plan) {
        List<VideoScriptWriter.StepInput> steps = new ArrayList<>();
        List<Integer> counts = lineCounts(recipe, plan);
        for (int i = 0; i < recipe.steps().size(); i++) {
            StepSnapshot step = recipe.steps().get(i);
            List<ClipRef> clips = stepClips(plan, i);
            List<String> shown = clips.isEmpty() ? List.of() : lineActions(clips.size(), counts.get(i)).stream()
                    .map(line -> String.join(", then ", line.stream().map(k -> DishLook.action(clips.get(k).prompt())).toList())).toList();
            steps.add(new VideoScriptWriter.StepInput(step.type() == RecipeStepType.PREPARATION ? "chuẩn bị" : "nấu",
                    step.duration(), step.instruction(), step.notes(), step.ingredients(), step.tools(), shown));
        }
        VideoScript script = scriptWriter.write(new VideoScriptWriter.ScriptInput(recipe.title(), recipe.category(),
                recipe.description(), recipe.prep(), recipe.cook(), recipe.servings(),
                recipe.difficulty() == null ? null : difficultyLabel(recipe.difficulty()),
                recipe.ingredients().stream().map(RecipeVideoServiceImpl::spoken).toList(),
                recipe.tools().stream().map(RecipeVideoServiceImpl::spoken).toList(), steps));
        return new VideoPlan(plan.theme(), plan.steps(), script, null);
    }

    /** Makes the voices first, then sizes the clips to generate after the parts they are really shown in. */
    private VideoPlan withVoices(RecipeSnapshot recipe, VideoPlan plan, VideoCosts.Payer payer) {
        List<List<VideoScript.Line>> scenes = narrations(recipe, plan);
        List<Segment> segments = narrate(scenes.stream().flatMap(List::stream).toList(), payer);

        // The step scenes come right before the outro.
        int firstStep = scenes.size() - 1 - recipe.steps().size();
        int at = scenes.subList(0, firstStep).stream().mapToInt(List::size).sum();
        Map<String, Map<Integer, Integer>> lengths = clipLibrary.lengths(plan.steps().stream()
                .flatMap(step -> step.clips().stream()).map(ClipRef::code).distinct().toList());
        List<StepPlan> steps = new ArrayList<>();
        for (int i = 0; i < plan.steps().size(); i++) {
            StepPlan step = plan.steps().get(i);
            int lines = scenes.get(firstStep + i).size();
            List<ClipRef> clips = new ArrayList<>(step.clips());
            List<List<Integer>> shown = lineActions(clips.size(), lines);
            for (int line = 0; line < lines; line++) {
                for (int k : shown.get(line)) {
                    clips.set(k, sized(clips.get(k), segments.get(at + line).seconds() / shown.get(line).size(),
                            lengths.getOrDefault(clips.get(k).code(), Map.of())));
                }
            }
            at += lines;
            steps.add(new StepPlan(step.icon(), clips));
        }
        return new VideoPlan(plan.theme(), steps, plan.script(), segments);
    }

    /**
     * How long the action's missing clips must be, and how many angles it takes to fill its {@code seconds} on
     * screen. Clips the library has are as long as they are ({@code have}: variant to seconds), so a short one
     * needs another angle.
     */
    private ClipRef sized(ClipRef clip, double seconds, Map<Integer, Integer> have) {
        double speed = clipProperties.getPlaybackSpeed() > 0 ? clipProperties.getPlaybackSpeed() : 1;
        double slowest = clipProperties.getMinPlaybackSpeed() > 0
                ? Math.min(clipProperties.getMinPlaybackSpeed(), speed) : speed;
        Integer length = null;
        double left = seconds;
        int angles = 0;
        while (angles < VideoActionCatalog.VARIANTS.size() && (angles == 0 || left > MAX_STRETCH_SECONDS)) {
            Integer known = have.get(angles);
            // A 0.8x clip of 5 s fills 6.25 s.
            if (known == null && length == null) length = VideoClipLibrary.clampLength(left * speed, clipProperties);
            left -= (known == null ? length : known) / slowest;
            angles++;
        }
        return clip.sized(length, angles);
    }

    /**
     * Generates and measures the voice of every line. When the real voices make the video too long, the lines are
     * shortened once more and only the changed ones are read again. A line without a voice is timed by estimate.
     */
    private List<Segment> narrate(List<VideoScript.Line> lines, VideoCosts.Payer payer) {
        List<Double> wanted = lines.stream().map(VideoScript.Line::seconds).toList();
        List<String> texts = new ArrayList<>(fit(lines.stream().map(VideoScript.Line::text).toList(), wanted).texts());
        List<VideoNarrator.Voice> voices = new ArrayList<>(speakAll(texts, payer));

        double needed = needs(texts, voices).stream().mapToDouble(Double::doubleValue).sum();
        if (needed > MAX_MEASURED_SECONDS) {
            double pauses = texts.size() * MEASURED_PAUSE_SECONDS;
            double ratio = Math.max(0.1, (MAX_MEASURED_SECONDS - 5 - pauses) / (needed - pauses));
            List<Integer> changed = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) {
                String shorter = shorten(texts.get(i), Math.max(MIN_SEGMENT_CHARS, (int) (texts.get(i).length() * ratio)));
                if (shorter.equals(texts.get(i))) continue;
                texts.set(i, shorter);
                changed.add(i);
            }
            List<VideoNarrator.Voice> again = speakAll(changed.stream().map(texts::get).toList(), payer);
            for (int k = 0; k < changed.size(); k++) voices.set(changed.get(k), again.get(k));
        }

        List<Double> seconds = settle(needs(texts, voices), wanted, MAX_MEASURED_SECONDS);
        List<Segment> segments = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i++) {
            VideoNarrator.Voice voice = voices.get(i);
            segments.add(new Segment(texts.get(i), seconds.get(i), voice == null ? null : voice.url(),
                    voice == null ? 0 : voice.seconds()));
        }
        return segments;
    }

    private List<VideoNarrator.Voice> speakAll(List<String> texts, VideoCosts.Payer payer) {
        return narrator.speak(texts.stream().map(RecipeVideoServiceImpl::spokenText).toList(), payer);
    }

    private static List<Double> needs(List<String> texts, List<VideoNarrator.Voice> voices) {
        List<Double> needs = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i++) {
            needs.add(voices.get(i) == null ? speak(texts.get(i)) : voices.get(i).seconds() + MEASURED_PAUSE_SECONDS);
        }
        return needs;
    }

    /** "4 quả Trứng"; tools stored as "×2" read "2 Nồi". */
    private static String spoken(VideoSlides.Row row) {
        return (row.quantity().startsWith("×") ? row.quantity().substring(1) + " " + row.name()
                : row.quantity() + " " + row.name()).trim();
    }

    /** One need per action: as many angles as its longest time on screen needs. */
    private static List<VideoClipLibrary.ClipNeed> clipNeeds(VideoPlan plan) {
        Map<String, VideoClipLibrary.ClipNeed> needs = new LinkedHashMap<>();
        for (StepPlan step : plan.steps()) {
            for (ClipRef clip : step.clips() == null ? List.<ClipRef>of() : step.clips()) {
                needs.merge(clip.code(), new VideoClipLibrary.ClipNeed(clip.code(), clip.prompt(),
                                clip.angles() == null ? clip.variant() + 1 : Math.max(clip.variant() + 1, clip.angles()),
                                clip.seconds() == null ? 0 : clip.seconds()),
                        (a, b) -> new VideoClipLibrary.ClipNeed(a.code(), a.basePrompt(),
                                Math.max(a.variants(), b.variants()), Math.max(a.lengthSeconds(), b.lengthSeconds())));
            }
        }
        return new ArrayList<>(needs.values());
    }

    private String toJson(VideoPlan plan) {
        try {
            return objectMapper.writeValueAsString(plan);
        } catch (RuntimeException e) {
            log.warn("Could not store the video plan", e);
            return null;
        }
    }

    private VideoPlan fromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            VideoPlan plan = objectMapper.readValue(json, VideoPlan.class);
            return plan == null || plan.theme() == null || plan.steps() == null ? null : plan;
        } catch (RuntimeException e) {
            log.warn("Could not read the stored video plan", e);
            return null;
        }
    }

    // ---------------------------------------------------------------- scenes

    /**
     * What is said in every scene, in the order of {@link #buildScenes}: the script's lines, else the template
     * narration. A step with clips lasts as long as its voice (and no less than its clips need to be seen).
     */
    private static List<List<VideoScript.Line>> narrations(RecipeSnapshot recipe, VideoPlan plan) {
        VideoScript script = plan.script();
        List<List<VideoScript.Line>> scenes = new ArrayList<>();

        StringBuilder intro = new StringBuilder(recipe.title()).append(". ");
        if (recipe.category() != null && !recipe.category().isBlank()) {
            intro.append("Thuộc danh mục ").append(recipe.category()).append(". ");
        }
        if (!recipe.description().isEmpty()) intro.append(endSentence(recipe.description()));
        scenes.add(lineOr(script == null ? null : script.intro(), intro.toString().trim()));

        List<String> facts = new ArrayList<>();
        if (recipe.prep() != null) facts.add("thời gian chuẩn bị " + recipe.prep() + " phút");
        if (recipe.cook() != null) facts.add("thời gian nấu " + recipe.cook() + " phút");
        if (recipe.servings() != null) facts.add("dành cho " + recipe.servings() + " người");
        if (recipe.difficulty() != null) facts.add("độ khó " + difficultyLabel(recipe.difficulty()));
        scenes.add(lineOr(script == null ? null : script.overview(),
                facts.isEmpty() ? "Cùng xem tổng quan công thức."
                        : "Tổng quan công thức: " + String.join(", ", facts) + "."));

        addListNarrations(scenes, recipe.tools(), "Dụng cụ cần chuẩn bị gồm có: ", script == null ? null : script.tools());
        addListNarrations(scenes, recipe.ingredients(), "Nguyên liệu gồm có: ", script == null ? null : script.ingredients());

        List<Integer> counts = lineCounts(recipe, plan);
        List<List<VideoScript.Line>> stepLines = script == null || script.steps() == null ? List.of() : script.steps();
        for (int i = 0; i < recipe.steps().size(); i++) {
            int actions = stepClips(plan, i).size();
            List<VideoScript.Line> lines = i < stepLines.size() ? stepLines.get(i) : null;
            if (lines == null || lines.isEmpty() || lines.size() > Math.max(1, actions)) {
                String narration = stepNarration(recipe.steps().get(i), i + 1);
                int count = Math.min(counts.get(i), Math.max(1, narration.length() / MIN_SEGMENT_CHARS));
                lines = splitNarration(narration, count).stream().map(text -> new VideoScript.Line(text, 0)).toList();
            }
            if (actions > 0) {
                List<List<Integer>> shown = lineActions(actions, lines.size());
                List<VideoScript.Line> timed = new ArrayList<>();
                for (int k = 0; k < lines.size(); k++) {
                    timed.add(new VideoScript.Line(lines.get(k).text(), shown.get(k).size() * MIN_ACTION_SECONDS));
                }
                lines = timed;
            }
            scenes.add(lines);
        }

        scenes.add(lineOr(script == null ? null : script.outro(),
                "Món " + recipe.title() + " đã hoàn thành. Chúc bạn ngon miệng và hẹn gặp lại!"));
        return scenes;
    }

    private static List<VideoScript.Line> lineOr(VideoScript.Line line, String narration) {
        return List.of(line == null ? new VideoScript.Line(narration, 0) : line);
    }

    /** One scene per {@link #ROWS_PER_SLIDE} rows; the script's line (if any) is read on the first one. */
    private static void addListNarrations(List<List<VideoScript.Line>> scenes, List<VideoSlides.Row> rows,
                                          String prefix, VideoScript.Line line) {
        for (int start = 0; start < rows.size(); start += ROWS_PER_SLIDE) {
            List<VideoSlides.Row> group = rows.subList(start, Math.min(rows.size(), start + ROWS_PER_SLIDE));
            scenes.add(lineOr(start == 0 ? line : null, (start == 0 ? prefix : "Tiếp theo: ")
                    + String.join(", ", group.stream().map(RecipeVideoServiceImpl::spoken).toList()) + "."));
        }
    }

    private static List<ClipRef> stepClips(VideoPlan plan, int step) {
        StepPlan stepPlan = step < plan.steps().size() ? plan.steps().get(step) : null;
        return stepPlan == null || stepPlan.clips() == null ? List.of() : stepPlan.clips();
    }

    private List<Scene> buildScenes(RecipeSnapshot recipe, VideoPlan plan) {
        VideoTheme theme = plan.theme();
        Iterator<List<Segment>> segments = segments(recipe, plan).iterator();
        List<Scene> scenes = new ArrayList<>();

        List<String> introPhotos = photoEmbedder.embed(recipe.photos(),
                VideoSlides.INTRO_PHOTO_SIZE, VideoSlides.INTRO_PHOTO_SIZE);
        scenes.add(Scene.slide(seconds -> slides.intro(theme, recipe.category(), recipe.title(),
                recipe.description(), introPhotos, photoSeconds(seconds, introPhotos.size())), segments.next()));
        scenes.add(Scene.slide(seconds -> slides.overview(theme, recipe.prep(), recipe.cook(), recipe.servings(),
                recipe.difficulty() == null ? "–" : capitalize(difficultyLabel(recipe.difficulty())),
                difficultyLevel(recipe.difficulty())), segments.next()));
        addListScenes(scenes, segments, theme, "DỤNG CỤ", "Dụng cụ", null, recipe.tools(), false);
        addListScenes(scenes, segments, theme, "NGUYÊN LIỆU", "Nguyên liệu",
                recipe.servings() == null ? null : "cho " + recipe.servings() + " phần", recipe.ingredients(), true);

        Map<String, Map<Integer, VideoClipLibrary.ReadyClip>> readyClips = clipLibrary.readyClips(plan.steps().stream()
                .flatMap(step -> step.clips() == null ? Stream.<ClipRef>empty() : step.clips().stream())
                .map(ClipRef::code).distinct().toList());
        for (int i = 0; i < recipe.steps().size(); i++) {
            StepPlan stepPlan = i < plan.steps().size() ? plan.steps().get(i) : null;
            String icon = stepPlan != null && stepPlan.icon() != null ? stepPlan.icon() : "bowl";
            List<List<VideoClipLibrary.ReadyClip>> videos = stepClips(plan, i).stream()
                    .map(ref -> angles(ref, readyClips.getOrDefault(ref.code(), Map.of()))).toList();
            scenes.add(stepScene(theme, recipe.steps().get(i), i + 1, recipe.steps().size(), icon, videos, segments.next()));
        }

        scenes.add(Scene.slide(seconds -> slides.outro(theme, recipe.title()), segments.next()));
        return scenes;
    }

    /** The planned angle of the action first, then its other ready angles; empty when the action has no clip. */
    private static List<VideoClipLibrary.ReadyClip> angles(ClipRef ref, Map<Integer, VideoClipLibrary.ReadyClip> ready) {
        List<VideoClipLibrary.ReadyClip> angles = new ArrayList<>();
        if (ready.containsKey(ref.variant())) angles.add(ready.get(ref.variant()));
        ready.forEach((variant, clip) -> {
            if (variant != ref.variant()) angles.add(clip);
        });
        return angles;
    }

    /**
     * The segments of every scene: those planned with their voices, or timed by estimate when there are none (or
     * the recipe changed since and they no longer match its scenes).
     */
    private static List<List<Segment>> segments(RecipeSnapshot recipe, VideoPlan plan) {
        List<List<VideoScript.Line>> scenes = narrations(recipe, plan);
        List<VideoScript.Line> lines = scenes.stream().flatMap(List::stream).toList();
        List<Segment> flat = plan.segments();
        if (flat == null || flat.size() != lines.size()) {
            Timing timing = fit(lines.stream().map(VideoScript.Line::text).toList(),
                    lines.stream().map(VideoScript.Line::seconds).toList());
            flat = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                flat.add(new Segment(timing.texts().get(i), timing.seconds().get(i), null, 0));
            }
        }
        List<List<Segment>> out = new ArrayList<>();
        int at = 0;
        for (List<VideoScript.Line> scene : scenes) {
            out.add(flat.subList(at, at + scene.size()));
            at += scene.size();
        }
        return out;
    }

    /** One slide per {@link #ROWS_PER_SLIDE} rows. */
    private void addListScenes(List<Scene> scenes, Iterator<List<Segment>> segments, VideoTheme theme, String kicker,
                               String title, String subtitle, List<VideoSlides.Row> rows, boolean ingredients) {
        for (int start = 0; start < rows.size(); start += ROWS_PER_SLIDE) {
            List<VideoSlides.Row> group = rows.subList(start, Math.min(rows.size(), start + ROWS_PER_SLIDE));
            boolean wide = group.size() <= 7;
            String art = ingredients ? VideoArt.hero(theme.decoration(), wide ? 640 : 480)
                    : VideoArt.icon("bowl", wide ? 640 : 480);
            String heading = start == 0 ? title : title + " (tiếp)";
            scenes.add(Scene.slide(seconds -> slides.list(theme, kicker, heading, subtitle, group, art), segments.next()));
        }
    }

    /**
     * A step: every segment plays the clips of its actions next to the step's text. An action without a clip shows
     * the clip of the action before it (or after); only a step with no clip at all shows its slide.
     */
    private Scene stepScene(VideoTheme theme, StepSnapshot step, int index, int total, String icon,
                            List<List<VideoClipLibrary.ReadyClip>> actions, List<Segment> segments) {
        String kicker = "BƯỚC " + index + " · " + (step.type() == RecipeStepType.PREPARATION ? "CHUẨN BỊ" : "NẤU");
        List<String> badges = new ArrayList<>();
        if (step.duration() != null && step.duration() > 0) badges.add(step.duration() + " phút");
        Matcher temperature = TEMPERATURE.matcher(step.instruction());
        if (temperature.find()) badges.add(temperature.group(1) + "°C");
        List<List<VideoClipLibrary.ReadyClip>> shown = fillMissing(actions);
        List<List<List<VideoClipLibrary.ReadyClip>>> videos = lineActions(shown.size(), segments.size()).stream()
                .map(line -> line.stream().map(shown::get).toList()).toList();
        return new Scene(
                seconds -> slides.step(theme, kicker, index, total, step.instruction(), step.ingredients(), step.tools(),
                        badges, step.notes(), icon),
                () -> slides.stepFrame(theme, kicker, index, total, step.instruction(), step.ingredients(), badges),
                segments, videos);
    }

    static List<List<VideoClipLibrary.ReadyClip>> fillMissing(List<List<VideoClipLibrary.ReadyClip>> actions) {
        List<VideoClipLibrary.ReadyClip> last = actions.stream().filter(a -> !a.isEmpty()).findFirst().orElse(null);
        if (last == null) return List.of();
        List<List<VideoClipLibrary.ReadyClip>> filled = new ArrayList<>();
        for (List<VideoClipLibrary.ReadyClip> action : actions) {
            if (!action.isEmpty()) last = action;
            filled.add(last);
        }
        return filled;
    }

    // ---------------------------------------------------------------- timing

    /** Narration and seconds of every segment after {@link #fit}: the video lasts under 4 minutes. */
    record Timing(List<String> texts, List<Double> seconds) { }

    /**
     * Fits the segments into at most {@value VideoScriptWriter#MAX_VIDEO_SECONDS} seconds. A segment never lasts
     * less than its voice needs (text length / speaking rate + a pause), so the voices don't overlap; a requested
     * length (from the script, 0 = none) is kept when it is longer. Narration too long for that is shortened at
     * sentence breaks. There is no minimum: a short recipe makes a short video.
     */
    static Timing fit(List<String> texts, List<Double> requested) {
        List<String> out = new ArrayList<>(texts);
        double target = VideoScriptWriter.MAX_VIDEO_SECONDS - 5;
        for (int pass = 0; pass < 3 && speakSeconds(out) > target; pass++) {
            double chars = out.stream().mapToInt(text -> spokenText(text).length()).sum();
            double ratio = Math.max(0.1, (target - out.size() * SPEECH_PAUSE_SECONDS) * NARRATION_CHARS_PER_SECOND / chars);
            for (int i = 0; i < out.size(); i++) {
                int max = Math.max(MIN_SEGMENT_CHARS, (int) (out.get(i).length() * ratio));
                if (out.get(i).length() > max) out.set(i, shorten(out.get(i), max));
            }
        }

        return new Timing(out, settle(out.stream().map(RecipeVideoServiceImpl::speak).toList(), requested,
                VideoScriptWriter.MAX_VIDEO_SECONDS));
    }

    /**
     * Seconds of every segment: what its voice needs, or the requested length (0 = none) when that is longer. If
     * the video then lasts over {@code max}, the extra time is taken back in proportion.
     */
    static List<Double> settle(List<Double> needs, List<Double> requested, double max) {
        int n = needs.size();
        double[] seconds = new double[n];
        double total = 0;
        double slack = 0;
        for (int i = 0; i < n; i++) {
            double wanted = i < requested.size() && requested.get(i) != null ? requested.get(i) : 0;
            seconds[i] = Math.max(needs.get(i), Math.min(wanted, MAX_SEGMENT_SECONDS));
            total += seconds[i];
            slack += seconds[i] - needs.get(i);
        }
        if (total > max) {
            double cut = slack <= 0 ? 0 : Math.min(1, (total - max + 5) / slack);
            for (int i = 0; i < n; i++) seconds[i] -= (seconds[i] - needs.get(i)) * cut;
            total = Arrays.stream(seconds).sum();
            if (total > max) log.warn("Recipe video narration needs {} seconds, more than {}", Math.round(total), max);
        }
        List<Double> rounded = new ArrayList<>(n);
        for (double value : seconds) rounded.add(Math.ceil(value * 100) / 100);
        return rounded;
    }

    /** Seconds the voice needs for the text, with a short pause before the next segment. */
    private static double speak(String text) {
        return spokenText(text).length() / NARRATION_CHARS_PER_SECOND + SPEECH_PAUSE_SECONDS;
    }

    /** What the TTS reads for a narration text; subtitles show the text itself. */
    private static String spokenText(String text) {
        return SpeechText.normalize(truncate(text, MAX_NARRATION_CHARS));
    }

    private static double speakSeconds(List<String> texts) {
        return texts.stream().mapToDouble(RecipeVideoServiceImpl::speak).sum();
    }

    /** "Bước N, loại, khoảng X phút." + instruction (+ note when it fits), at most ~200 characters. */
    static String stepNarration(StepSnapshot step, int index) {
        StringBuilder head = new StringBuilder("Bước ").append(index).append(", ")
                .append(step.type() == RecipeStepType.PREPARATION ? "chuẩn bị" : "nấu");
        if (step.duration() != null && step.duration() > 0) head.append(", khoảng ").append(step.duration()).append(" phút");
        head.append(". ");
        String body = step.instruction().isEmpty() ? "" : endSentence(step.instruction());
        if (!step.notes().isEmpty()) {
            String withNote = (body + " Lưu ý: " + endSentence(step.notes())).trim();
            if (head.length() + withNote.length() <= MAX_STEP_NARRATION_CHARS) body = withNote;
        }
        return shorten((head + body).trim(), MAX_STEP_NARRATION_CHARS);
    }

    /** Cuts at the last sentence end (or else word) before {@code max}, ending with a full stop. */
    static String shorten(String text, int max) {
        if (text.length() <= max) return text;
        String cut = text.substring(0, max);
        int sentence = Math.max(cut.lastIndexOf(". "), Math.max(cut.lastIndexOf("! "), cut.lastIndexOf("? ")));
        if (sentence >= max / 2) return cut.substring(0, sentence + 1);
        int space = cut.lastIndexOf(' ');
        String words = (space > 0 ? cut.substring(0, space) : cut).replaceAll("[\\s,;:–-]+$", "");
        return words + ".";
    }

    /** Splits narration into up to {@code parts} pieces of similar length at sentence, clause or word breaks. */
    static List<String> splitNarration(String text, int parts) {
        List<String> out = new ArrayList<>();
        String rest = text.trim();
        for (int left = parts; left > 1 && !rest.isEmpty(); left--) {
            int cut = breakNear(rest, rest.length() / left);
            if (cut <= 0 || cut >= rest.length()) break;
            String piece = rest.substring(0, cut).trim();
            if (!piece.isEmpty()) out.add(piece);
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
        return out.isEmpty() ? List.of(text) : out;
    }

    private static int breakNear(String text, int target) {
        int from = (int) (target * 0.6);
        int to = Math.min(text.length() - 1, (int) Math.ceil(target * 1.4));
        for (String marks : new String[]{".!?", ",;:"}) {
            int best = -1;
            for (int i = from; i <= to; i++) {
                if (marks.indexOf(text.charAt(i)) >= 0 && i + 1 < text.length() && text.charAt(i + 1) == ' '
                        && (best < 0 || Math.abs(i - target) < Math.abs(best - target))) {
                    best = i;
                }
            }
            if (best >= 0) return best + 1;
        }
        int best = -1;
        for (int i = from; i <= to; i++) {
            if (text.charAt(i) == ' ' && (best < 0 || Math.abs(i - target) < Math.abs(best - target))) best = i;
        }
        return best;
    }

    // ---------------------------------------------------------------- Shotstack edit

    private Map<String, Object> buildEdit(UUID recipeId, List<Scene> scenes) {
        List<Map<String, Object>> subtitles = new ArrayList<>();
        List<Map<String, Object>> visuals = new ArrayList<>();
        List<Map<String, Object>> frames = new ArrayList<>();
        List<Map<String, Object>> voices = new ArrayList<>();

        // Every segment starts when the previous one ends and lasts its planned seconds; its voice starts with it
        // and is never longer than the segment, so the whole video lasts what the timing says.
        double start = 0;
        for (Scene scene : scenes) {
            List<Shot> shots = new ArrayList<>();
            for (int k = 0; k < scene.segments().size(); k++) {
                Segment segment = scene.segments().get(k);
                voices.add(voiceClip(segment, start));
                if (subtitlesEnabled) {
                    double spoken = segment.voiceSeconds() > 0 ? segment.voiceSeconds()
                            : speak(segment.text()) - SPEECH_PAUSE_SECONDS;
                    VideoSubtitles.cues(segment.text(), start, spoken).forEach(cue -> subtitles.add(VideoSubtitles.clip(cue)));
                }
                List<List<VideoClipLibrary.ReadyClip>> shown = k < scene.videos().size() && !scene.videos().get(k).isEmpty()
                        ? scene.videos().get(k) : List.of(List.of());
                double share = segment.seconds() / shown.size();
                for (int a = 0; a < shown.size(); a++) {
                    shots.addAll(shots(shown.get(a), start + a * share, share,
                            clipProperties.getPlaybackSpeed(), clipProperties.getMinPlaybackSpeed()));
                }
                start += segment.seconds();
            }
            addVisuals(scene, shots, visuals, frames);
        }

        // The first track is on top.
        List<Map<String, Object>> tracks = new ArrayList<>();
        for (List<Map<String, Object>> clips : List.of(subtitles, visuals, frames, voices, music.clips(recipeId, start))) {
            if (!clips.isEmpty()) tracks.add(Map.of("clips", clips));
        }
        Map<String, Object> timeline = new LinkedHashMap<>();
        timeline.put("background", "#FFFFFF");
        if (!subtitles.isEmpty()) timeline.put("fonts", List.of(Map.of("src", subtitleFontUrl)));
        timeline.put("tracks", tracks);

        Map<String, Object> edit = new LinkedHashMap<>();
        edit.put("timeline", timeline);
        edit.put("output", Map.of("format", "mp4", "resolution", "1080", "aspectRatio", "16:9"));
        return edit;
    }

    private Map<String, Object> voiceClip(Segment segment, double start) {
        Map<String, Object> voice = new LinkedHashMap<>();
        voice.put("asset", segment.voiceUrl() == null ? narrator.promptAsset(spokenText(segment.text()))
                : Map.of("type", "audio", "src", segment.voiceUrl()));
        voice.put("start", round(start));
        voice.put("length", "auto");
        return voice;
    }

    /**
     * Adds the scene's shots: AI clips in the window of one frame that stays under them, the slide for the rest.
     * Neighbouring slide shots are one clip, so the slide doesn't start its animation again.
     */
    private static void addVisuals(Scene scene, List<Shot> shots, List<Map<String, Object>> visuals,
                                   List<Map<String, Object>> frames) {
        Map<String, Object> frame = null;
        for (int i = 0; i < shots.size(); ) {
            boolean slide = shots.get(i).clip() == null;
            int end = i;
            while (end < shots.size() && (shots.get(end).clip() == null) == slide) end++;
            double from = shots.get(i).start();
            double seconds = shots.get(end - 1).start() + shots.get(end - 1).seconds() - from;
            if (slide) {
                visuals.add(slideClip(scene.slide().apply(seconds), from, seconds));
            } else {
                if (frame == null) frame = scene.frame().get();
                frames.add(slideClip(frame, from, seconds));
                for (Shot shot : shots.subList(i, end)) visuals.add(videoClip(shot));
            }
            i = end;
        }
    }

    private static Map<String, Object> slideClip(Map<String, Object> asset, double start, double seconds) {
        Map<String, Object> slide = new LinkedHashMap<>();
        slide.put("asset", asset);
        slide.put("start", round(start));
        slide.put("length", length(start, seconds));
        slide.put("width", VideoSlides.WIDTH);
        slide.put("height", VideoSlides.HEIGHT);
        return slide;
    }

    /** A muted action clip playing in the window of the step frame. */
    private static Map<String, Object> videoClip(Shot shot) {
        Map<String, Object> asset = new LinkedHashMap<>();
        asset.put("type", "video");
        asset.put("src", shot.clip().url());
        asset.put("volume", 0);
        if (Math.abs(shot.speed() - 1) > 0.001) asset.put("speed", shot.speed());

        Map<String, Object> clip = new LinkedHashMap<>();
        clip.put("asset", asset);
        clip.put("start", round(shot.start()));
        clip.put("length", length(shot.start(), shot.seconds()));
        clip.put("width", VideoSlides.CLIP_WIDTH);
        clip.put("height", VideoSlides.CLIP_HEIGHT);
        clip.put("fit", "crop");
        clip.put("position", "center");
        clip.put("offset", Map.of("x", VideoSlides.CLIP_OFFSET_X, "y", VideoSlides.CLIP_OFFSET_Y));
        clip.put("transition", Map.of("in", "fade"));
        return clip;
    }

    /** Something on screen for a while: an AI clip, or the scene's slide when {@code clip} is null. */
    record Shot(VideoClipLibrary.ReadyClip clip, double start, double seconds, double speed) { }

    /**
     * Fills the time of an action with its angles: a clip too short for what is left is slowed down to
     * {@code minSpeed}, then the next angle follows; when all were shown they play again. Only an action without
     * any angle shows the slide.
     */
    static List<Shot> shots(List<VideoClipLibrary.ReadyClip> angles, double start, double seconds,
                            double normalSpeed, double minSpeed) {
        if (angles.isEmpty()) return List.of(new Shot(null, start, seconds, 1));
        List<Shot> shots = new ArrayList<>();
        double left = seconds;
        for (int i = 0; left > 0.05; i++) {
            VideoClipLibrary.ReadyClip clip = angles.get(i % angles.size());
            double speed = clipSpeed(clip.seconds(), left, normalSpeed, minSpeed);
            double shown = clip.seconds() <= 0 ? left : Math.min(left, clip.seconds() / speed);
            double rest = left - shown;
            if (rest > 0 && rest <= MAX_STRETCH_SECONDS && i >= angles.size() - 1) {
                shown = left;
                speed = Math.floor(clip.seconds() / left * 1000) / 1000;
            } else if (rest > 0.05 && rest < MIN_SHOT_SECONDS) {
                // What follows must not flash by: give it some of this clip's time.
                shown = Math.max(Math.min(shown, MIN_SHOT_SECONDS), left - MIN_SHOT_SECONDS);
            }
            shots.add(new Shot(clip, start + seconds - left, shown, speed));
            left -= shown;
        }
        return shots;
    }

    /**
     * Playback speed of a {@code clipSeconds} clip shown for {@code segmentSeconds}: the configured speed when
     * the clip is long enough, else slower so it just fills the segment, but never below {@code minSpeed}.
     */
    static double clipSpeed(double clipSeconds, double segmentSeconds, double normalSpeed, double minSpeed) {
        double normal = normalSpeed > 0 ? normalSpeed : 1;
        if (clipSeconds <= 0 || segmentSeconds <= 0) return normal;
        double fill = clipSeconds / segmentSeconds;
        if (fill >= normal) return normal;
        double floor = minSpeed > 0 ? Math.min(minSpeed, normal) : normal;
        return Math.round(Math.max(floor, fill) * 1000) / 1000.0;
    }

    /** Between the rounded start and end, so neighbouring clips leave no gap and never overlap. */
    private static double length(double start, double seconds) {
        return round(round(start + seconds) - round(start));
    }

    private static double round(double seconds) {
        return Math.round(seconds * 100) / 100.0;
    }

    // ---------------------------------------------------------------- helpers

    private static String displayName(RecipeIngredient link) {
        if (link == null) {
            return null;
        }
        return blankToNull(link.getIngredient().getName());
    }

    private static String displayName(RecipeTool link) {
        if (link == null) {
            return null;
        }
        return blankToNull(link.getTool().getName());
    }

    private static String unitName(RecipeIngredient link) {
        return link.getUnit() == null ? null : link.getUnit().getName();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String amount(BigDecimal quantity, String unit) {
        StringBuilder value = new StringBuilder();
        if (quantity != null) value.append(quantity.stripTrailingZeros().toPlainString()).append(' ');
        if (unit != null && !unit.isBlank()) value.append(unit.trim()).append(' ');
        return value.toString();
    }

    private static String difficultyLabel(DifficultyEnum difficulty) {
        return switch (difficulty) {
            case EASY -> "dễ";
            case MEDIUM -> "trung bình";
            case HARD -> "khó";
        };
    }

    private static int difficultyLevel(DifficultyEnum difficulty) {
        if (difficulty == null) return 0;
        return switch (difficulty) {
            case EASY -> 1;
            case MEDIUM -> 2;
            case HARD -> 3;
        };
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String endSentence(String text) {
        String trimmed = text.trim();
        return trimmed.matches(".*[.!?…]$") ? trimmed : trimmed + ".";
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private record RecipeSnapshot(String title, String category, String description, Integer prep, Integer cook,
                                  Integer servings, DifficultyEnum difficulty, List<VideoSlides.Row> ingredients,
                                  List<VideoSlides.Row> tools, List<StepSnapshot> steps, List<String> photos) { }

    record StepSnapshot(RecipeStepType type, Integer duration, String instruction, String notes,
                        List<String> ingredients, List<String> tools) { }

    /**
     * One part of the video. Segment k shows the actions {@code videos[k]} (each a list of angles) one after another
     * inside {@code frame}, or the slide when there are none; the slide is built from its seconds (the intro spreads its photos over them).
     */
    private record Scene(DoubleFunction<Map<String, Object>> slide, Supplier<Map<String, Object>> frame,
                         List<Segment> segments, List<List<List<VideoClipLibrary.ReadyClip>>> videos) {
        static Scene slide(DoubleFunction<Map<String, Object>> slide, List<Segment> segments) {
            return new Scene(slide, null, segments, List.of());
        }
    }
}
