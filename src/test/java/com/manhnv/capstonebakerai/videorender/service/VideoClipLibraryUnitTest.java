package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.videorender.client.GeneratedAsset;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.composer.VideoActionCatalog;
import com.manhnv.capstonebakerai.videorender.config.VideoClipProperties;
import com.manhnv.capstonebakerai.videorender.entity.VideoActionClip;
import com.manhnv.capstonebakerai.videorender.exception.VideoRenderErrorCode;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.repository.VideoActionClipRepository;
import com.manhnv.capstonebakerai.videorender.repository.VideoDishLookRepository;
import com.manhnv.capstonebakerai.videorender.entity.VideoDishLook;
import com.manhnv.capstonebakerai.videorender.composer.DishLook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.videorender.exception.VideoRenderErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class VideoClipLibraryUnitTest {

    private final VideoActionClipRepository repository = mock(VideoActionClipRepository.class);
    private final ShotstackService shotstack = mock(ShotstackService.class);
    private final R2StorageService storage = mock(R2StorageService.class);
    private final VideoClipProperties properties = new VideoClipProperties();
    private final VideoCosts costs = mock(VideoCosts.class);
    private final VideoDishLookRepository dishRepository = mock(VideoDishLookRepository.class);
    private final RecipeVideoRenderRepository renderRepository = mock(RecipeVideoRenderRepository.class);
    private final VideoClipLibrary library =
            new VideoClipLibrary(repository, shotstack, storage, new VideoActionCatalog(), properties, costs, dishRepository,
                    renderRepository);
    private static final VideoCosts.Payer PAYER =
            new VideoCosts.Payer(UUID.randomUUID(), UUID.randomUUID(), "Bánh flan", UUID.randomUUID());

    @BeforeEach
    void setUp() {
        when(repository.findByActionCodeAndVariant(anyString(), anyInt())).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any())).thenAnswer(inv -> {
            VideoActionClip clip = inv.getArgument(0);
            clip.setId(UUID.randomUUID());
            return clip;
        });
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(storage.publicUrl(anyString())).thenAnswer(inv -> "https://r2/" + inv.getArgument(0));
        when(shotstack.downloadOutput(anyString())).thenReturn(new byte[]{1});
    }

    private static VideoActionClip clip(String status, int attempts) {
        return VideoActionClip.builder().id(UUID.randomUUID()).actionCode("whisk_eggs").variant(0)
                .basePrompt("hands whisking eggs").prompt("p").status(status).attempts(attempts)
                .generationId("g-1").updatedAt(Instant.now()).build();
    }

    // UTCID01
    @Test
    void requestClips_newAction_shouldQueueGenerationPerVariant() {
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-1", "queued", null, null));
        assertThat(library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 2)), PAYER)).isFalse();

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(shotstack, times(2)).generate(body.capture(), anyString());
        Map<String, Object> asset = (Map<String, Object>) body.getAllValues().get(1).get("asset");
        assertThat(asset).containsEntry("type", "video").containsEntry("model", "pixverse-v6-text-to-video");
        assertThat((String) asset.get("prompt")).startsWith("Hands whisking eggs. Overhead top-down shot.");
        assertThat((Map<String, Object>) asset.get("options")).containsEntry("resolution", "360p")
                .containsEntry("aspectRatio", "16:9").containsEntry("generateAudio", false);
        assertThat(body.getValue()).containsEntry("length", 5);
    }

    // UTCID02
    @Test
    void requestClips_generationDoneAtOnce_shouldUploadClipAndMarkDone() {
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-1", "done", "https://cdn.shotstack.io/a.mp4", null));
        library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1)), PAYER);
        verify(storage).upload(eq(R2BucketType.PUBLIC), startsWith("media/videos/clips/whisk_eggs-0-"), any(), eq("video/mp4"));
        ArgumentCaptor<VideoActionClip> saved = ArgumentCaptor.forClass(VideoActionClip.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("DONE");
        assertThat(saved.getValue().getUrl()).startsWith("https://r2/media/videos/clips/");
    }

    // UTCID03
    @Test
    void requestClips_allVariantsSettled_shouldNotGenerateAgain() {
        VideoActionClip done = clip("DONE", 1);
        VideoActionClip givenUp = clip("FAILED", 3);
        givenUp.setVariant(1);
        when(repository.findByActionCodeAndVariant("whisk_eggs", 0)).thenReturn(Optional.of(done));
        when(repository.findByActionCodeAndVariant("whisk_eggs", 1)).thenReturn(Optional.of(givenUp));
        when(repository.findAllByActionCodeIn(any())).thenReturn(List.of(done, givenUp));
        assertThat(library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 2)), PAYER)).isTrue();
        verify(shotstack, never()).generate(any(), anyString());
    }

    // UTCID04
    @Test
    void requestClips_failedClip_shouldRetryWithNewIdempotencyKey() {
        VideoActionClip failed = clip("FAILED", 1);
        when(repository.findByActionCodeAndVariant("whisk_eggs", 0)).thenReturn(Optional.of(failed));
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-2", "queued", null, null));
        library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1)), PAYER);
        verify(shotstack).generate(any(), startsWith(failed.getId() + "-2-"));
        assertThat(failed.getStatus()).isEqualTo("PENDING");
        assertThat(failed.getGenerationId()).isEqualTo("g-2");
    }

    // UTCID05
    @Test
    void requestClips_generateFails_shouldSaveClipAsFailed() {
        when(shotstack.generate(any(), anyString()))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack generate request failed"));
        library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1)), PAYER);
        ArgumentCaptor<VideoActionClip> saved = ArgumentCaptor.forClass(VideoActionClip.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("FAILED");
    }

    // UTCID06
    @Test
    void requestClips_libraryDisabled_shouldSkipGeneration() {
        properties.setEnabled(false);
        assertThat(library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "x", 1)), PAYER)).isTrue();
        assertThat(library.readyClips(List.of("whisk_eggs"))).isEmpty();
        verify(shotstack, never()).generate(any(), anyString());
    }

    // UTCID01
    @Test
    void lengths_libraryClips_shouldGiveTheirSecondsAndZeroWhenLost() {
        VideoActionClip ready = clip("DONE", 1);
        ready.setLengthSeconds(7);
        VideoActionClip lost = clip("FAILED", properties.getMaxAttempts());
        lost.setVariant(1);
        when(repository.findAllByActionCodeIn(any())).thenReturn(List.of(ready, lost));
        assertThat(library.lengths(List.of("whisk_eggs"))).isEqualTo(Map.of("whisk_eggs", Map.of(0, 7, 1, 0)));
    }

    // UTCID01
    @Test
    void settled_pendingOrMissingVariant_shouldReturnFalse() {
        when(repository.findAllByActionCodeIn(any())).thenReturn(List.of(clip("PENDING", 1)));
        assertThat(library.settled(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "x", 1)))).isFalse();
        when(repository.findAllByActionCodeIn(any())).thenReturn(List.of(clip("DONE", 1)));
        assertThat(library.settled(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "x", 1)))).isTrue();
        assertThat(library.settled(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "x", 2)))).isFalse();
    }

    // UTCID01
    @Test
    void refreshPendingClips_mixedStatuses_shouldMarkDoneOrFailed() {
        VideoActionClip ready = clip("PENDING", 1);
        VideoActionClip broken = clip("PENDING", 1);
        broken.setGenerationId("g-2");
        VideoActionClip stuck = clip("PENDING", 1);
        stuck.setGenerationId("g-3");
        stuck.setUpdatedAt(Instant.now().minus(2, ChronoUnit.HOURS));
        when(repository.findAllByStatus("PENDING")).thenReturn(List.of(ready, broken, stuck));
        when(shotstack.getGeneration("g-1")).thenReturn(new GeneratedAsset("g-1", "done", "https://cdn.shotstack.io/a.mp4", null));
        when(shotstack.getGeneration("g-2")).thenReturn(new GeneratedAsset("g-2", "failed", null, "bad prompt"));
        when(shotstack.getGeneration("g-3")).thenReturn(new GeneratedAsset("g-3", "processing", null, null));
        library.refreshPending();
        assertThat(ready.getStatus()).isEqualTo("DONE");
        assertThat(broken.getStatus()).isEqualTo("FAILED");
        assertThat(broken.getErrorMessage()).isEqualTo("bad prompt");
        assertThat(stuck.getStatus()).isEqualTo("FAILED");
    }

    private static final GeneratedAsset EMPTY_FILE = new GeneratedAsset("g-1", "done", "https://cdn.shotstack.io/empty.mp4", null);

    /** A pending clip whose finished file can't be downloaded since {@code minutes} ago. */
    private VideoActionClip brokenFile(int attempts, int minutes) {
        VideoActionClip clip = clip("PENDING", attempts);
        clip.setPrompt("Hands whisking eggs. Overhead.");
        when(repository.findAllByStatus("PENDING")).thenReturn(List.of(clip));
        when(shotstack.getGeneration("g-1")).thenReturn(EMPTY_FILE);
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack output is empty"))
                .when(shotstack).downloadOutput(anyString());
        ((Map<String, Instant>) org.springframework.test.util.ReflectionTestUtils.getField(library, "brokenFiles"))
                .put("g-1", Instant.now().minus(minutes, ChronoUnit.MINUTES));
        return clip;
    }

    // UTCID02
    @Test
    void refreshPendingClips_emptyFileForAWhile_shouldMakeTheClipAgainOnce() {
        VideoActionClip clip = brokenFile(1, 1);
        library.refreshPending();
        verify(shotstack, never()).generate(any(), anyString());
        assertThat(clip.getStatus()).isEqualTo("PENDING");

        brokenFile(1, 4);
        clip = repository.findAllByStatus("PENDING").get(0);
        when(costs.payerOf("g-1")).thenReturn(PAYER);
        when(costs.quote(anyString(), any())).thenReturn(0.42);
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-2", "queued", null, null));
        library.refreshPending();
        assertThat(clip.getStatus()).isEqualTo("PENDING");
        assertThat(clip.getGenerationId()).isEqualTo("g-2");
        // Asked in other words, or Shotstack would answer with the same empty file.
        assertThat(clip.getPrompt()).startsWith("Hands whisking eggs. Overhead.").isNotEqualTo("Hands whisking eggs. Overhead.");
        verify(costs).record(PAYER, "CLIP", 0.42, "g-2");
    }

    // UTCID03
    @Test
    void refreshPendingClips_emptyFileAgain_shouldGiveUp() {
        VideoActionClip clip = brokenFile(2, 4);
        library.refreshPending();
        assertThat(clip.getStatus()).isEqualTo("FAILED");
        verify(shotstack, never()).generate(any(), anyString());
    }

    // UTCID04
    @Test
    void refreshPendingClips_checkAlwaysFails_shouldStillTimeOut() {
        VideoActionClip lost = clip("PENDING", 1);
        lost.setUpdatedAt(Instant.now().minus(31, ChronoUnit.MINUTES));
        VideoActionClip recent = clip("PENDING", 1);
        when(repository.findAllByStatus("PENDING")).thenReturn(List.of(lost, recent));
        when(shotstack.getGeneration("g-1")).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "not found"));
        library.refreshPending();
        assertThat(lost.getStatus()).isEqualTo("FAILED");
        assertThat(recent.getStatus()).isEqualTo("PENDING");
    }

    // UTCID10
    @Test
    void requestClips_creditsRunOut_shouldStopAndTellWhatIsMissing() {
        java.util.List<VideoActionClip> saved = new java.util.ArrayList<>();
        when(repository.save(any())).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(repository.findByActionCodeAndVariant("mash_banana", 0)).thenAnswer(inv ->
                saved.stream().filter(c -> c.getActionCode().equals("mash_banana")).findFirst());
        when(costs.quote(anyString(), any())).thenReturn(0.42);
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-1", "queued", null, null))
                .thenThrow(new com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException("{\"available\":0.2}", null));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> library.request(List.of(
                new VideoClipLibrary.ClipNeed("mash_banana", "mashing a banana", 1),
                new VideoClipLibrary.ClipNeed("crack_eggs", "cracking eggs", 1),
                new VideoClipLibrary.ClipNeed("add_oats", "adding oats", 1)), PAYER))
                .isInstanceOf(VideoStoppedException.class).hasMessageContaining("cần thêm khoảng 0,84 credit, hiện còn 0,20");
        verify(shotstack, times(2)).generate(any(), anyString());
        // The refused clip keeps all its attempts for when there are credits again.
        VideoActionClip refused = saved.get(saved.size() - 1);
        assertThat(refused.getStatus()).isEqualTo("FAILED");
        assertThat(refused.getAttempts()).isZero();
    }

    // UTCID02
    @Test
    void progress_someFinished_shouldCountThem() {
        VideoActionClip failed = clip("FAILED", 3);
        failed.setVariant(1);
        VideoActionClip pending = clip("PENDING", 1);
        pending.setVariant(2);
        when(repository.findAllByActionCodeIn(any())).thenReturn(List.of(clip("DONE", 1), failed, pending));
        assertThat(library.progress(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "x", 3))))
                .isEqualTo(new VideoClipLibrary.Progress(2, 3));
    }

    // UTCID01
    @Test
    void knownActions_storedPrompts_shouldMergeWithBuiltIns() {
        when(repository.findActionPrompts()).thenReturn(List.<Object[]>of(new Object[]{"x_torch_meringue", "torching meringue"}));
        Map<String, String> actions = library.knownActions();
        assertThat(actions).containsKey("whisk_eggs").containsEntry("x_torch_meringue", "torching meringue");
    }

    // UTCID01
    @Test
    void dishLooks_newDish_shouldBeSavedOnceAndReadBack() {
        DishLook brownie = new DishLook("chocolate_brownie", "dark batter", "dark brownie slab", "square pan");
        library.rememberDish(brownie);
        ArgumentCaptor<VideoDishLook> saved = ArgumentCaptor.forClass(VideoDishLook.class);
        verify(dishRepository).save(saved.capture());
        when(dishRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(saved.getValue()));
        assertThat(library.knownDishes()).containsEntry("chocolate_brownie", brownie);

        when(dishRepository.existsById("chocolate_brownie")).thenReturn(true);
        library.rememberDish(brownie);
        library.rememberDish(null);
        library.rememberDish(new DishLook("banh_la", "", "", ""));
        verify(dishRepository, times(1)).save(any());
    }

    // UTCID02
    @Test
    void dishLooks_databaseError_shouldNotStopTheVideo() {
        when(dishRepository.findAllByOrderByCreatedAtDesc()).thenThrow(new IllegalStateException("db down"));
        when(dishRepository.existsById(anyString())).thenThrow(new IllegalStateException("db down"));
        assertThat(library.knownDishes()).isEmpty();
        library.rememberDish(new DishLook("flan", "custard", "caramel flan", "round tin"));
    }

    // UTCID07
    @Test
    void requestClips_builtInPromptChanged_shouldRegenerateClip() {
        String current = new VideoActionCatalog().builtIn().get("chop_ingredients");
        VideoActionClip old = clip("DONE", 1);
        old.setActionCode("chop_ingredients");
        old.setBasePrompt("chopping fruit and nuts on a wooden cutting board with a kitchen knife");
        old.setUrl("https://r2/old.mp4");
        when(repository.findByActionCodeAndVariant("chop_ingredients", 0)).thenReturn(Optional.of(old));
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-9", "queued", null, null));
        library.request(List.of(new VideoClipLibrary.ClipNeed("chop_ingredients", current, 1)), PAYER);
        assertThat(old.getStatus()).isEqualTo("PENDING");
        assertThat(old.getBasePrompt()).isEqualTo(current);
        assertThat(old.getPrompt()).startsWith("Chopping fresh ingredients");
        assertThat(old.getUrl()).isNull();
        verify(shotstack).generate(any(), startsWith(old.getId() + "-1-"));
    }

    // UTCID08
    @Test
    void requestClips_customActionDone_shouldKeepExistingClip() {
        VideoActionClip custom = clip("DONE", 1);
        custom.setActionCode("slice_beef");
        custom.setBasePrompt("slicing raw beef into strips");
        when(repository.findByActionCodeAndVariant("slice_beef", 0)).thenReturn(Optional.of(custom));
        library.request(List.of(new VideoClipLibrary.ClipNeed("slice_beef", "cutting beef sirloin thinly", 1)), PAYER);
        verify(shotstack, never()).generate(any(), anyString());
        assertThat(custom.getStatus()).isEqualTo("DONE");
    }

    // UTCID01
    @Test
    void readyClips_doneClips_shouldMapVariantToUrlAndLength() {
        VideoActionClip first = clip("DONE", 1);
        first.setUrl("https://r2/a0.mp4");
        VideoActionClip third = clip("DONE", 1);
        third.setVariant(2);
        third.setUrl("https://r2/a2.mp4");
        third.setLengthSeconds(8);
        VideoActionClip pending = clip("PENDING", 1);
        pending.setVariant(1);
        when(repository.findAllByActionCodeIn(any())).thenReturn(List.of(third, pending, first));
        // A clip made before lengths varied has none stored: it was made with the default 5 s.
        assertThat(library.readyClips(List.of("whisk_eggs"))).containsExactly(Map.entry("whisk_eggs", Map.of(
                0, new VideoClipLibrary.ReadyClip("https://r2/a0.mp4", 5),
                2, new VideoClipLibrary.ReadyClip("https://r2/a2.mp4", 8))));
    }

    // UTCID09
    @Test
    void requestClips_lengthFromScript_shouldGenerateThatLongWithinBounds() {
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-1", "queued", null, null));
        library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1, 7),
                new VideoClipLibrary.ClipNeed("slice_beef", "slicing raw beef", 1, 30)), PAYER);
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(shotstack, times(2)).generate(body.capture(), anyString());
        assertThat(body.getAllValues()).extracting(b -> b.get("length")).containsExactly(7, 10);
        ArgumentCaptor<VideoActionClip> created = ArgumentCaptor.forClass(VideoActionClip.class);
        verify(repository, times(2)).saveAndFlush(created.capture());
        assertThat(created.getAllValues()).extracting(VideoActionClip::getLengthSeconds).containsExactly(7, 10);
    }

    // UTCID01
    @Test
    void clampLength_requestedSeconds_shouldStayWithinBounds() {
        assertThat(VideoClipLibrary.clampLength(0, properties)).isEqualTo(5);
        assertThat(VideoClipLibrary.clampLength(1.2, properties)).isEqualTo(3);
        assertThat(VideoClipLibrary.clampLength(6.4, properties)).isEqualTo(6);
        assertThat(VideoClipLibrary.clampLength(14, properties)).isEqualTo(10);
    }

    private VideoActionClip doneClip() {
        VideoActionClip bad = clip("DONE", 2);
        bad.setPrompt("Hands whisking eggs. Overhead.");
        bad.setUrl("https://r2/bad.mp4");
        when(repository.findById(bad.getId())).thenReturn(Optional.of(bad));
        when(repository.claimForRegeneration(eq(bad.getId()), any())).thenReturn(1);
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-9", "queued", null, null));
        return bad;
    }

    // UTCID01
    @Test
    void regenerateClip_samePrompt_shouldVaryRequestSoShotstackMakesNewClip() {
        VideoActionClip bad = doneClip();
        library.regenerate(bad.getId(), null);
        assertThat(bad.getStatus()).isEqualTo("PENDING");
        // The old footage stays until the new clip is stored.
        assertThat(bad.getUrl()).isEqualTo("https://r2/bad.mp4");
        assertThat(bad.getPrompt()).startsWith("Hands whisking eggs. Overhead.").isNotEqualTo("Hands whisking eggs. Overhead.");
        // A second retake differs from the first one too.
        String first = bad.getPrompt();
        bad.setUrl("https://r2/bad2.mp4");
        library.regenerate(bad.getId(), " ");
        assertThat(bad.getPrompt()).isNotEqualTo(first).startsWith("Hands whisking eggs. Overhead.");
    }

    // UTCID02
    @Test
    void regenerateClip_newPrompt_shouldKeepCatalogPromptOfBuiltInAction() {
        VideoActionClip bad = doneClip();
        library.regenerate(bad.getId(), "one hand whisking eggs slowly");
        assertThat(bad.getPrompt()).startsWith("One hand whisking eggs slowly.");
        assertThat(bad.getBasePrompt()).isEqualTo("hands whisking eggs");
    }

    // UTCID05
    @Test
    void regenerateClip_newPromptOfCustomAction_shouldKeepBasePromptForOtherAngles() {
        VideoActionClip bad = doneClip();
        bad.setActionCode("slice_beef");
        bad.setBasePrompt("slicing raw beef into strips");
        library.regenerate(bad.getId(), "one hand slicing beef slowly");
        assertThat(bad.getPrompt()).startsWith("One hand slicing beef slowly.");
        assertThat(bad.getBasePrompt()).isEqualTo("slicing raw beef into strips");
    }

    // UTCID06
    @Test
    void regenerateClip_noCredits_shouldGoBackToOldClip() {
        VideoActionClip bad = doneClip();
        when(shotstack.generate(any(), anyString())).thenThrow(
                new com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException("{\"available\":0.2}", null));
        assertThatThrownBy(() -> library.regenerate(bad.getId(), null)).isInstanceOf(ResponseStatusException.class);
        assertThat(bad.getStatus()).isEqualTo("DONE");
        assertThat(bad.getUrl()).isEqualTo("https://r2/bad.mp4");
        assertThat(bad.getErrorMessage()).isNotBlank();
        // Nothing was made from this wording, so trying again doesn't use up another ending.
        String tried = bad.getPrompt();
        assertThatThrownBy(() -> library.regenerate(bad.getId(), null)).isInstanceOf(ResponseStatusException.class);
        assertThat(bad.getPrompt()).isEqualTo(tried);
    }

    // UTCID07
    @Test
    void regenerateClip_generationTimesOut_shouldGoBackToOldClip() {
        VideoActionClip bad = doneClip();
        library.regenerate(bad.getId(), null);
        bad.setUpdatedAt(Instant.now().minus(31, ChronoUnit.MINUTES));
        when(repository.findAllByStatus("PENDING")).thenReturn(List.of(bad));
        when(shotstack.getGeneration("g-9")).thenReturn(new GeneratedAsset("g-9", "processing", null, null));
        library.refreshPending();
        assertThat(bad.getStatus()).isEqualTo("DONE");
        assertThat(bad.getUrl()).isEqualTo("https://r2/bad.mp4");
        assertThat(bad.getErrorMessage()).isEqualTo("Generation timed out");
    }

    // UTCID08
    @Test
    void regenerateClip_generationDone_shouldReplaceOldClip() {
        VideoActionClip bad = doneClip();
        bad.setErrorMessage("Generation timed out");
        library.regenerate(bad.getId(), null);
        when(repository.findAllByStatus("PENDING")).thenReturn(List.of(bad));
        when(shotstack.getGeneration("g-9")).thenReturn(new GeneratedAsset("g-9", "done", "https://cdn.shotstack.io/a.mp4", null));
        library.refreshPending();
        assertThat(bad.getStatus()).isEqualTo("DONE");
        assertThat(bad.getUrl()).startsWith("https://r2/media/videos/clips/whisk_eggs-0-");
        assertThat(bad.getErrorMessage()).isNull();
    }

    // UTCID03
    @Test
    void regenerateClip_alreadyGenerating_shouldThrowConflict() {
        VideoActionClip bad = doneClip();
        when(repository.claimForRegeneration(eq(bad.getId()), any())).thenReturn(0);
        assertThatThrownBy(() -> library.regenerate(bad.getId(), null)).isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(VideoRenderErrorCode.VIDEO_CLIP_IN_PROGRESS);
        verify(shotstack, never()).generate(any(), anyString());
    }

    // UTCID04
    @Test
    void regenerateClip_unknownClip_shouldThrowNotFound() {
        assertThatThrownBy(() -> library.regenerate(UUID.randomUUID(), null)).isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(VideoRenderErrorCode.VIDEO_CLIP_NOT_FOUND);
    }

    // UTCID01
    @Test
    void requestClips_costs_shouldCountNewClipAtItsPriceAndReusedOneAsFree() {
        VideoActionClip ready = clip("DONE", 1);
        when(repository.findByActionCodeAndVariant("whisk_eggs", 0)).thenReturn(Optional.of(ready));
        when(costs.quote(anyString(), any())).thenReturn(0.6945);
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-new", "queued", null, null));
        library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 2)), PAYER);
        verify(costs).record(eq(PAYER), eq("REUSED_CLIP"), eq(0.0), anyString());
        verify(costs).record(PAYER, "CLIP", 0.6945, "g-new");
    }

    // UTCID02
    @Test
    void requestClips_shotstackAlreadyHasClip_shouldCountItAsFree() {
        when(costs.quote(anyString(), any())).thenReturn(0.6945);
        when(shotstack.generate(any(), anyString())).thenReturn(new GeneratedAsset("g-old", "done", "https://cdn/x.mp4", null));
        library.request(List.of(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1)), PAYER);
        verify(costs).record(PAYER, "CLIP", 0.0, "g-old");
    }

    // UTCID03
    @Test
    void refreshClips_generationFailed_shouldTakeItsCostBack() {
        VideoActionClip pending = clip("PENDING", 1);
        pending.setGenerationId("g-bad");
        when(repository.findAllByStatus("PENDING")).thenReturn(List.of(pending));
        when(shotstack.getGeneration("g-bad")).thenReturn(new GeneratedAsset("g-bad", "failed", null, "nsfw"));
        library.refreshPending();
        verify(costs).refund("g-bad");
    }

    /** A clip in the library that can be deleted. */
    private VideoActionClip deletableClip(String status, String url) {
        VideoActionClip clip = clip(status, 1);
        clip.setUrl(url);
        when(repository.findById(clip.getId())).thenReturn(Optional.of(clip));
        when(repository.deleteUnlessPending(clip.getId())).thenReturn(1);
        when(storage.publicObjectKey("https://r2/a.mp4")).thenReturn(Optional.of("a.mp4"));
        return clip;
    }

    private void assertDeleteRefused(UUID clipId, VideoRenderErrorCode code) {
        assertThatThrownBy(() -> library.delete(clipId)).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
        verify(storage, never()).delete(any(), anyString());
    }

    // UTCID01
    @Test
    void deleteClip_doneClip_shouldDeleteRowAndFile() {
        VideoActionClip clip = deletableClip("DONE", "https://r2/a.mp4");
        assertThat(library.delete(clip.getId())).isSameAs(clip);
        verify(repository).deleteUnlessPending(clip.getId());
        verify(storage).delete(R2BucketType.PUBLIC, "a.mp4");
    }

    // UTCID02
    @Test
    void deleteClip_failedClipWithoutFile_shouldDeleteRowOnly() {
        VideoActionClip clip = deletableClip("FAILED", null);
        library.delete(clip.getId());
        verify(repository).deleteUnlessPending(clip.getId());
        verify(storage, never()).delete(any(), anyString());
    }

    // UTCID03
    @Test
    void deleteClip_unknownClip_shouldThrowNotFound() {
        assertDeleteRefused(UUID.randomUUID(), VideoRenderErrorCode.VIDEO_CLIP_NOT_FOUND);
    }

    // UTCID04
    @Test
    void deleteClip_pendingClip_shouldThrowConflict() {
        VideoActionClip clip = deletableClip("PENDING", "https://r2/a.mp4");
        assertDeleteRefused(clip.getId(), VideoRenderErrorCode.VIDEO_CLIP_GENERATING);
        verify(repository, never()).deleteUnlessPending(any());
    }

    // UTCID05
    @Test
    void deleteClip_videoBeingMade_shouldThrowConflict() {
        VideoActionClip clip = deletableClip("DONE", "https://r2/a.mp4");
        when(renderRepository.existsByStatusIn(List.of("PLANNING", "GENERATING_CLIPS", "PROCESSING"))).thenReturn(true);
        assertDeleteRefused(clip.getId(), VideoRenderErrorCode.VIDEO_CLIP_IN_USE);
        verify(repository, never()).deleteUnlessPending(any());
    }

    // UTCID06
    @Test
    void deleteClip_regeneratedMeanwhile_shouldThrowConflictAndKeepFile() {
        VideoActionClip clip = deletableClip("DONE", "https://r2/a.mp4");
        when(repository.deleteUnlessPending(clip.getId())).thenReturn(0);
        assertDeleteRefused(clip.getId(), VideoRenderErrorCode.VIDEO_CLIP_GENERATING);
    }

    // UTCID07
    @Test
    void deleteClip_storageFails_shouldThrowSoTheTransactionRollsBack() {
        VideoActionClip clip = deletableClip("DONE", "https://r2/a.mp4");
        doThrow(new IllegalStateException("R2 down")).when(storage).delete(R2BucketType.PUBLIC, "a.mp4");
        assertThatThrownBy(() -> library.delete(clip.getId())).hasMessage("R2 down");
    }
}
