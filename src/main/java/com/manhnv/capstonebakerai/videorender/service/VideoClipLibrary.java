package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.videorender.client.GeneratedAsset;
import com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.composer.DishLook;
import com.manhnv.capstonebakerai.videorender.composer.VideoActionCatalog;
import com.manhnv.capstonebakerai.videorender.config.VideoClipProperties;
import com.manhnv.capstonebakerai.videorender.entity.VideoActionClip;
import com.manhnv.capstonebakerai.videorender.entity.VideoCostEntry;
import com.manhnv.capstonebakerai.videorender.entity.VideoDishLook;
import com.manhnv.capstonebakerai.videorender.exception.VideoRenderErrorCode;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.repository.VideoActionClipRepository;
import com.manhnv.capstonebakerai.videorender.repository.VideoDishLookRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Library of reusable AI clips of baking actions. A clip (action code + camera-angle variant) is generated
 * the first time a recipe video needs it, copied to R2 and reused by every later video, so each clip is
 * paid for once.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VideoClipLibrary {
    public static final String PENDING = "PENDING";
    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";
    /** Statuses of a video that may still need clips or be reading their files. */
    private static final List<String> ACTIVE_RENDERS = List.of("PLANNING", "GENERATING_CLIPS", "PROCESSING");
    private static final Duration STUCK_SUBMIT = Duration.ofMinutes(5);
    /** A finished clip whose file can't be downloaded (Shotstack sometimes delivers an empty one) is made again after this. */
    private static final Duration BROKEN_FILE = Duration.ofMinutes(3);
    /** Endings that make a retake a new request without changing what the clip shows. */
    private static final List<String> RETAKES = List.of(" Calm, steady hands.", " Soft natural daylight.",
            " Clean, tidy kitchen counter.", " Smooth, unhurried movement.");

    /**
     * Clips a step needs: {@code variants} angles (0..variants-1) of one action, generated {@code lengthSeconds}
     * long (0: the configured default). The length only applies to clips not in the library yet: a clip that
     * exists is reused whatever its length, so it is still paid for once.
     */
    public record ClipNeed(String code, String basePrompt, int variants, int lengthSeconds) {
        public ClipNeed(String code, String basePrompt, int variants) {
            this(code, basePrompt, variants, 0);
        }
    }

    /** A clip ready to show: its R2 URL and the seconds it lasts at normal speed. */
    public record ReadyClip(String url, double seconds) { }

    /** Needed clips that are finished, out of all of them. */
    public record Progress(int finished, int total) { }

    private final VideoActionClipRepository clipRepository;
    private final ShotstackService shotstackService;
    private final R2StorageService storageService;
    private final VideoActionCatalog catalog;
    private final VideoClipProperties properties;
    private final VideoCosts costs;
    private final VideoDishLookRepository dishRepository;
    private final RecipeVideoRenderRepository renderRepository;

    /** When the file of a finished generation first could not be downloaded, by generation id. */
    private final Map<String, Instant> brokenFiles = new ConcurrentHashMap<>();

    public boolean enabled() {
        return properties.isEnabled();
    }

    /** Built-in actions plus the ones the LLM added to the library earlier, code to base prompt. */
    public Map<String, String> knownActions() {
        Map<String, String> actions = new LinkedHashMap<>(catalog.builtIn());
        try {
            for (Object[] row : clipRepository.findActionPrompts()) {
                if (row[0] instanceof String code && row[1] instanceof String prompt) actions.putIfAbsent(code, prompt);
            }
        } catch (RuntimeException e) {
            log.warn("Could not load custom video actions", e);
        }
        return actions;
    }

    /** The dishes described so far, by code, newest first. */
    public Map<String, DishLook> knownDishes() {
        Map<String, DishLook> dishes = new LinkedHashMap<>();
        try {
            for (VideoDishLook dish : dishRepository.findAllByOrderByCreatedAtDesc()) {
                dishes.put(dish.getCode(), new DishLook(dish.getCode(), dish.getRaw(), dish.getFinished(), dish.getVessel()));
            }
        } catch (RuntimeException e) {
            log.warn("Could not load the dishes of the clip library", e);
        }
        return dishes;
    }

    /** Keeps a new dish's look, so clips of it made for later videos match the ones made now. */
    public void rememberDish(DishLook dish) {
        if (dish == null || !dish.described()) return;
        try {
            if (dishRepository.existsById(dish.code())) return;
            dishRepository.save(VideoDishLook.builder().code(dish.code()).raw(dish.raw())
                    .finished(dish.finished()).vessel(dish.vessel()).build());
        } catch (RuntimeException e) {
            log.warn("Could not save the look of dish {}", dish.code(), e);
        }
    }

    /**
     * Starts generating every needed clip the library does not have yet (and retries failed ones that have
     * attempts left); {@code payer} is the video they are counted for. Returns true when no needed clip is still
     * generating.
     *
     * @throws VideoStoppedException when Shotstack has too few credits for a clip; those already started are kept
     */
    public boolean request(Collection<ClipNeed> needs, VideoCosts.Payer payer) {
        if (!enabled()) return true;
        try {
            startMissing(needs, payer);
        } catch (InsufficientCreditsException e) {
            throw VideoStoppedException.noCredits(missingCredits(needs), e);
        }
        return settled(needs);
    }

    private void startMissing(Collection<ClipNeed> needs, VideoCosts.Payer payer) {
        for (ClipNeed need : merge(needs)) {
            for (int variant = 0; variant < need.variants(); variant++) {
                VideoActionClip clip = clipRepository.findByActionCodeAndVariant(need.code(), variant)
                        .orElse(null);
                if (clip == null) {
                    clip = create(need, variant);
                    if (clip == null) {
                        recordReuse(payer, need.code(), variant);
                        continue;
                    }
                    submit(clip, payer);
                } else if (staleBuiltIn(clip, need)) {
                    // The built-in prompt was changed since this clip was made: make it again.
                    clip.setBasePrompt(need.basePrompt());
                    clip.setPrompt(VideoActionCatalog.prompt(need.basePrompt(), variant));
                    clip.setUrl(null);
                    clip.setAttempts(0);
                    submit(clip, payer);
                } else if (!FAILED.equals(clip.getStatus())) {
                    recordReuse(payer, need.code(), variant);
                } else if (clip.getAttempts() < properties.getMaxAttempts()) {
                    submit(clip, payer);
                }
            }
        }
    }

    /** What the needed clips the library still lacks would cost; null when Shotstack doesn't say. */
    private Double missingCredits(Collection<ClipNeed> needs) {
        double total = 0;
        for (ClipNeed need : merge(needs)) {
            for (int variant = 0; variant < need.variants(); variant++) {
                VideoActionClip clip = clipRepository.findByActionCodeAndVariant(need.code(), variant).orElse(null);
                if (clip != null && (!FAILED.equals(clip.getStatus()) || clip.getAttempts() >= properties.getMaxAttempts())) {
                    continue;
                }
                int seconds = clip == null ? clampLength(need.lengthSeconds(), properties) : lengthOf(clip);
                Double credits = price(seconds, generationRequest(need.basePrompt(), seconds));
                if (credits == null) return null;
                total += credits;
            }
        }
        return total;
    }

    /** The price depends on the model, its options and the length, not on the prompt. */
    private Double price(int seconds, Map<String, Object> request) {
        return costs.quote(properties.getModel() + " " + properties.getResolution() + " "
                + properties.getGenerateAudio() + " " + seconds + "s", request);
    }

    private void recordReuse(VideoCosts.Payer payer, String code, int variant) {
        if (payer.renderId() == null) return;
        costs.record(payer, VideoCostEntry.REUSED_CLIP, 0.0, "reuse-" + payer.renderId() + "-" + code + "-" + variant);
    }

    /** True when every needed clip is DONE or FAILED (nothing still generating). */
    public boolean settled(Collection<ClipNeed> needs) {
        Progress progress = progress(needs);
        return progress.finished() == progress.total();
    }

    /** How many of the needed clips are finished (ready, or given up on). */
    public Progress progress(Collection<ClipNeed> needs) {
        if (!enabled()) return new Progress(0, 0);
        Map<String, Integer> wanted = new HashMap<>();
        merge(needs).forEach(n -> wanted.put(n.code(), n.variants()));
        if (wanted.isEmpty()) return new Progress(0, 0);
        Map<String, Set<Integer>> settled = new HashMap<>();
        for (VideoActionClip clip : clipRepository.findAllByActionCodeIn(wanted.keySet())) {
            if (!PENDING.equals(clip.getStatus())) {
                settled.computeIfAbsent(clip.getActionCode(), k -> new HashSet<>()).add(clip.getVariant());
            }
        }
        int finished = 0;
        int total = 0;
        for (Map.Entry<String, Integer> entry : wanted.entrySet()) {
            Set<Integer> have = settled.getOrDefault(entry.getKey(), Set.of());
            for (int variant = 0; variant < entry.getValue(); variant++) {
                total++;
                if (have.contains(variant)) finished++;
            }
        }
        return new Progress(finished, total);
    }

    /** Ready clips of each action (URL and length), by variant. */
    public Map<String, Map<Integer, ReadyClip>> readyClips(Collection<String> codes) {
        Map<String, Map<Integer, ReadyClip>> clips = new HashMap<>();
        if (!enabled() || codes.isEmpty()) return clips;
        clipRepository.findAllByActionCodeIn(new HashSet<>(codes)).stream()
                .filter(c -> DONE.equals(c.getStatus()) && c.getUrl() != null)
                .sorted(Comparator.comparingInt(VideoActionClip::getVariant))
                .forEach(c -> clips.computeIfAbsent(c.getActionCode(), k -> new LinkedHashMap<>())
                        .put(c.getVariant(), new ReadyClip(c.getUrl(), lengthOf(c))));
        return clips;
    }

    /**
     * Seconds of the clips the library has or is making, by action and variant; 0 for one that failed for good,
     * which will never fill any time.
     */
    public Map<String, Map<Integer, Integer>> lengths(Collection<String> codes) {
        Map<String, Map<Integer, Integer>> lengths = new HashMap<>();
        if (!enabled() || codes.isEmpty()) return lengths;
        for (VideoActionClip clip : clipRepository.findAllByActionCodeIn(new HashSet<>(codes))) {
            boolean lost = FAILED.equals(clip.getStatus()) && clip.getAttempts() >= properties.getMaxAttempts();
            lengths.computeIfAbsent(clip.getActionCode(), k -> new HashMap<>())
                    .put(clip.getVariant(), lost ? 0 : lengthOf(clip));
        }
        return lengths;
    }

    /** A requested clip length kept within the configured bounds; 0 or less: the default length. */
    public static int clampLength(double seconds, VideoClipProperties properties) {
        if (!(seconds > 0)) return properties.getLengthSeconds();
        int min = Math.max(1, properties.getMinLengthSeconds());
        int max = Math.max(min, properties.getMaxLengthSeconds());
        return (int) Math.max(min, Math.min(max, Math.round(seconds)));
    }

    private int lengthOf(VideoActionClip clip) {
        return clip.getLengthSeconds() != null && clip.getLengthSeconds() > 0
                ? clip.getLengthSeconds() : properties.getLengthSeconds();
    }

    /**
     * A built-in action's clip made from an older version of its prompt. Clips of actions the LLM added keep
     * the prompt of whoever created them first, so two recipes describing them differently don't flip-flop.
     */
    private boolean staleBuiltIn(VideoActionClip clip, ClipNeed need) {
        return catalog.isBuiltIn(clip.getActionCode()) && !PENDING.equals(clip.getStatus())
                && !Objects.equals(clip.getBasePrompt(), need.basePrompt());
    }

    /** Checks every clip still generating with Shotstack; stores finished ones on R2. Called by the poller. */
    public void refreshPending() {
        Instant now = Instant.now();
        for (VideoActionClip clip : clipRepository.findAllByStatus(PENDING)) {
            try {
                if (clip.getGenerationId() == null) {
                    if (clip.getUpdatedAt() != null && clip.getUpdatedAt().isBefore(now.minus(STUCK_SUBMIT))) {
                        fail(clip, "Generation was never submitted");
                    }
                    continue;
                }
                GeneratedAsset asset = shotstackService.getGeneration(clip.getGenerationId());
                if (asset.done()) {
                    collect(clip, asset.url(), now);
                } else if (asset.failed()) {
                    fail(clip, asset.error() == null ? "Generation failed" : asset.error());
                    costs.refund(clip.getGenerationId());
                }
            } catch (RuntimeException e) {
                log.warn("Video clip {} #{} not checked yet: {}", clip.getActionCode(), clip.getVariant(), e.getMessage());
            }
            // Also when checking it fails every time (e.g. Shotstack no longer knows it), or videos would wait for it.
            if (PENDING.equals(clip.getStatus()) && clip.getUpdatedAt() != null && clip.getUpdatedAt()
                    .isBefore(now.minus(Duration.ofMinutes(properties.getGenerationTimeoutMinutes())))) {
                brokenFiles.remove(clip.getGenerationId());
                fail(clip, "Generation timed out");
            }
        }
    }

    /** Stores a finished clip; one whose file stays empty or missing is made again once, then given up on. */
    private void collect(VideoActionClip clip, String url, Instant now) {
        String generationId = clip.getGenerationId();
        byte[] video;
        try {
            video = shotstackService.downloadOutput(url);
        } catch (RuntimeException e) {
            Instant since = brokenFiles.putIfAbsent(generationId, now);
            if (since == null || since.isAfter(now.minus(BROKEN_FILE))) throw e;
            brokenFiles.remove(generationId);
            if (clip.getAttempts() >= Math.min(2, properties.getMaxAttempts())) {
                fail(clip, "The generated file could not be downloaded");
                return;
            }
            log.warn("Video clip {} #{} has a broken file, making it again", clip.getActionCode(), clip.getVariant());
            // Worded differently, or Shotstack would give the same broken file again.
            clip.setPrompt(retake(clip.getPrompt()));
            submit(clip, costs.payerOf(generationId));
            return;
        }
        brokenFiles.remove(generationId);
        store(clip, video);
    }

    /** Pre-generates the built-in actions that look the same in any recipe, in {@code variants} angles. Returns how many clips were started. */
    public int warmUp(int variants) {
        int count = Math.max(1, Math.min(variants, VideoActionCatalog.VARIANTS.size()));
        long before = clipRepository.findAllByStatus(PENDING).size();
        request(catalog.builtIn().entrySet().stream()
                .filter(e -> VideoActionCatalog.dishScene(e.getKey()) == null)
                .map(e -> new ClipNeed(e.getKey(), e.getValue(), count)).toList(), VideoCosts.Payer.LIBRARY);
        return (int) (clipRepository.findAllByStatus(PENDING).size() - before);
    }

    /** Every clip of the library, by action and angle; only those in {@code status} when given. */
    public List<VideoActionClip> clips(String status) {
        return clipRepository.findAllByOrderByActionCodeAscVariantAsc().stream()
                .filter(c -> !notBlank(status) || status.trim().equalsIgnoreCase(c.getStatus())).toList();
    }

    /**
     * Makes a bad clip again, optionally from a new description. Videos already rendered keep the old footage;
     * ones waiting for clips wait for the new one. The old footage stays in the library until the new clip is
     * stored, and is used again when making it fails. The description only applies to this clip: the action's base
     * prompt, which its other angles are made from, is kept.
     */
    public VideoActionClip regenerate(UUID clipId, String newPrompt) {
        if (!enabled()) throw new AppException(VideoRenderErrorCode.VIDEO_CLIP_LIBRARY_DISABLED);
        VideoActionClip current = findClip(clipId);
        String prompt = notBlank(newPrompt)
                ? VideoActionCatalog.prompt(newPrompt, current.getVariant()) : current.getPrompt();
        // Shotstack answers a request it already generated with that same clip, so the prompt must differ.
        // After a failed try there is no such clip, so the wording is kept.
        if (current.getUrl() != null && current.getErrorMessage() == null && prompt.equals(current.getPrompt())) prompt = retake(prompt);

        if (clipRepository.claimForRegeneration(clipId, Instant.now()) == 0) {
            throw new AppException(VideoRenderErrorCode.VIDEO_CLIP_IN_PROGRESS);
        }
        VideoActionClip clip = findClip(clipId);
        clip.setPrompt(prompt);
        clip.setAttempts(0);
        submit(clip, VideoCosts.Payer.LIBRARY);
        return clip;
    }

    /**
     * Deletes a clip and its file for good. Videos already rendered are not affected; a later video that needs the
     * clip makes it again. When the file can't be deleted the clip is kept (rolled back), so it can be tried again.
     */
    @Transactional
    public VideoActionClip delete(UUID clipId) {
        VideoActionClip clip = clipRepository.findById(clipId)
                .orElseThrow(() -> new AppException(VideoRenderErrorCode.VIDEO_CLIP_NOT_FOUND));
        if (PENDING.equals(clip.getStatus())) throw new AppException(VideoRenderErrorCode.VIDEO_CLIP_GENERATING);
        if (renderRepository.existsByStatusIn(ACTIVE_RENDERS)) {
            throw new AppException(VideoRenderErrorCode.VIDEO_CLIP_IN_USE);
        }
        // Regeneration may have taken the clip since it was read.
        if (clipRepository.deleteUnlessPending(clipId) == 0) {
            throw new AppException(VideoRenderErrorCode.VIDEO_CLIP_GENERATING);
        }
        if (clip.getUrl() != null) {
            storageService.publicObjectKey(clip.getUrl()).ifPresentOrElse(
                    key -> storageService.delete(R2BucketType.PUBLIC, key),
                    () -> log.warn("File of deleted video clip {} is not in the public bucket: {}", clipId, clip.getUrl()));
        }
        return clip;
    }

    private VideoActionClip findClip(UUID clipId) {
        return clipRepository.findById(clipId)
                .orElseThrow(() -> new AppException(VideoRenderErrorCode.VIDEO_CLIP_NOT_FOUND));
    }

    /** The same shot worded a little differently: each retake moves on to the next ending. */
    private static String retake(String prompt) {
        int used = -1;
        for (int i = 0; i < RETAKES.size(); i++) {
            if (prompt.endsWith(RETAKES.get(i))) used = i;
        }
        if (used + 1 == RETAKES.size()) {
            throw new AppException(VideoRenderErrorCode.VIDEO_CLIP_RETAKE_LIMIT_REACHED);
        }
        String original = used < 0 ? prompt : prompt.substring(0, prompt.length() - RETAKES.get(used).length());
        return original + RETAKES.get(used + 1);
    }

    private VideoActionClip create(ClipNeed need, int variant) {
        try {
            return clipRepository.saveAndFlush(VideoActionClip.builder()
                    .actionCode(need.code()).variant(variant).basePrompt(need.basePrompt())
                    .prompt(VideoActionCatalog.prompt(need.basePrompt(), variant))
                    .lengthSeconds(clampLength(need.lengthSeconds(), properties))
                    .status(PENDING).attempts(0).build());
        } catch (DataIntegrityViolationException e) {
            // Another request created the same clip meanwhile: it is generating it.
            return null;
        }
    }

    private void submit(VideoActionClip clip, VideoCosts.Payer payer) {
        clip.setAttempts(clip.getAttempts() + 1);
        clip.setStatus(PENDING);
        clip.setErrorMessage(null);
        clip.setGenerationId(null);
        clipRepository.save(clip);
        Map<String, Object> request = generationRequest(clip.getPrompt(), lengthOf(clip));
        Double credits = price(lengthOf(clip), request);
        GeneratedAsset asset;
        try {
            asset = shotstackService.generate(request,
                    // Never reused: attempts restart at 1 when a clip is made again, and Shotstack answers a known
                    // key with the clip it made before.
                    clip.getId() + "-" + clip.getAttempts() + "-" + UUID.randomUUID());
        } catch (InsufficientCreditsException e) {
            // Not the clip's fault: it can be tried again once there are credits.
            clip.setAttempts(clip.getAttempts() - 1);
            fail(clip, e.getReason());
            throw e;
        } catch (RuntimeException e) {
            log.error("Could not start video clip {} #{}", clip.getActionCode(), clip.getVariant(), e);
            fail(clip, e.getMessage());
            return;
        }
        clip.setGenerationId(asset.id());
        clipRepository.save(clip);
        // Done at once: Shotstack had already made this exact clip and gives it again for free.
        if (!asset.failed()) costs.record(payer, VideoCostEntry.CLIP, asset.done() ? Double.valueOf(0) : credits, asset.id());
        if (asset.done()) {
            try {
                store(clip, shotstackService.downloadOutput(asset.url()));
            } catch (RuntimeException e) {
                log.warn("Could not store video clip {} #{} yet", clip.getActionCode(), clip.getVariant(), e);
            }
        } else if (asset.failed()) {
            fail(clip, asset.error() == null ? "Generation failed" : asset.error());
        }
    }

    private Map<String, Object> generationRequest(String prompt, int lengthSeconds) {
        Map<String, Object> options = new LinkedHashMap<>();
        if (notBlank(properties.getResolution())) options.put("resolution", properties.getResolution());
        if (notBlank(properties.getAspectRatio())) options.put("aspectRatio", properties.getAspectRatio());
        if (properties.getGenerateAudio() != null) options.put("generateAudio", properties.getGenerateAudio());
        Map<String, Object> asset = new LinkedHashMap<>();
        asset.put("type", "video");
        asset.put("prompt", prompt);
        asset.put("model", properties.getModel());
        if (!options.isEmpty()) asset.put("options", options);
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("asset", asset);
        request.put("length", lengthSeconds);
        return request;
    }

    private void store(VideoActionClip clip, byte[] video) {
        String key = "media/videos/clips/" + clip.getActionCode() + "-" + clip.getVariant() + "-" + UUID.randomUUID() + ".mp4";
        storageService.upload(R2BucketType.PUBLIC, key, video, "video/mp4");
        clip.setUrl(storageService.publicUrl(key));
        clip.setStatus(DONE);
        clip.setErrorMessage(null);
        clipRepository.save(clip);
    }

    /** Gives up on a generation: a clip made again goes back to its old footage, keeping the error to show. */
    private void fail(VideoActionClip clip, String error) {
        clip.setStatus(clip.getUrl() == null ? FAILED : DONE);
        clip.setErrorMessage(error == null ? null : error.length() <= 2000 ? error : error.substring(0, 2000));
        clipRepository.save(clip);
    }

    private static List<ClipNeed> merge(Collection<ClipNeed> needs) {
        Map<String, ClipNeed> merged = new LinkedHashMap<>();
        for (ClipNeed need : needs) {
            if (need == null || need.code() == null || need.basePrompt() == null || need.variants() <= 0) continue;
            merged.merge(need.code(), need, (a, b) -> a.variants() >= b.variants() ? a : b);
        }
        return new ArrayList<>(merged.values());
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
