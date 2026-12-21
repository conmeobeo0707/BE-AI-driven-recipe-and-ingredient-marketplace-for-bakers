package com.manhnv.capstonebakerai.videorender.service.impl;

import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.MediaStatus;
import com.manhnv.capstonebakerai.media.enums.MediaType;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.videorender.event.ShotstackRenderVerifiedEvent;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.MediaCleanupService;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.notification.enums.NotificationRefType;
import com.manhnv.capstonebakerai.notification.service.NotificationService;
import com.manhnv.capstonebakerai.videorender.dto.request.CreateRecipeVideoRequest;
import com.manhnv.capstonebakerai.videorender.dto.response.RecipeVideoRenderResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.recipe.entity.RecipeImage;
import com.manhnv.capstonebakerai.recipe.entity.RecipeIngredient;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.recipe.entity.RecipeStep;
import com.manhnv.capstonebakerai.recipe.entity.RecipeTool;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.recipe.helper.RecipeMediaHelper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeStepImageRepository;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.composer.VideoDesign;
import com.manhnv.capstonebakerai.videorender.composer.VideoPhotoEmbedder;
import com.manhnv.capstonebakerai.videorender.composer.VideoScript;
import com.manhnv.capstonebakerai.videorender.composer.VideoScriptWriter;
import com.manhnv.capstonebakerai.videorender.composer.VideoSlides;
import com.manhnv.capstonebakerai.videorender.composer.VideoTheme;
import com.manhnv.capstonebakerai.videorender.composer.VideoThemeSelector;
import com.manhnv.capstonebakerai.videorender.config.VideoClipProperties;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;
import com.manhnv.capstonebakerai.videorender.service.VideoCosts;
import com.manhnv.capstonebakerai.videorender.service.VideoMusic;
import com.manhnv.capstonebakerai.videorender.service.VideoNarrator;
import com.manhnv.capstonebakerai.videorender.service.VideoRenderJobDispatcher;
import tools.jackson.databind.json.JsonMapper;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.user.entity.User;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import com.manhnv.capstonebakerai.recipe.exception.RecipeErrorCode;
import com.manhnv.capstonebakerai.videorender.exception.VideoRenderErrorCode;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class RecipeVideoServiceImplUnitTest {

    private final ShotstackService shotstackService = mock(ShotstackService.class);
    private final RecipeVideoRenderRepository renderRepository = mock(RecipeVideoRenderRepository.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final R2StorageService storageService = mock(R2StorageService.class);
    private final MediaCleanupService cleanupService = mock(MediaCleanupService.class);
    private final VideoThemeSelector themeSelector = mock(VideoThemeSelector.class);
    private final VideoSlides slides = mock(VideoSlides.class);
    private final VideoPhotoEmbedder photoEmbedder = mock(VideoPhotoEmbedder.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final VideoClipLibrary clipLibrary = mock(VideoClipLibrary.class);
    private final VideoClipProperties clipProperties = new VideoClipProperties();
    private final VideoScriptWriter scriptWriter = mock(VideoScriptWriter.class);
    private final VideoRenderJobDispatcher jobDispatcher = mock(VideoRenderJobDispatcher.class);
    private final VideoNarrator narrator = mock(VideoNarrator.class);
    private final VideoCosts costs = mock(VideoCosts.class);
    private final VideoMusic music = mock(VideoMusic.class);
    /** Background planning jobs, run by {@link #createAndPlan}. */
    private final List<Runnable> jobs = new ArrayList<>();
    private final Map<UUID, RecipeVideoRender> renders = new java.util.HashMap<>();

    private RecipeVideoServiceImpl service;
    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private Recipe recipe;

    @BeforeEach
    void setUp() {
        service = new RecipeVideoServiceImpl(shotstackService, renderRepository, recipeRepository, mediaRepository, storageService,
                new RecipeMediaHelper(mediaRepository, mock(RecipeStepImageRepository.class), cleanupService),
                mock(PlatformTransactionManager.class), themeSelector, slides, photoEmbedder, notificationService,
                clipLibrary, clipProperties, JsonMapper.builder().build(), scriptWriter, jobDispatcher, narrator, costs, music);
        // No voice could be made, unless a test says otherwise: timed by estimate, read while rendering.
        when(narrator.speak(anyList(), any())).thenAnswer(inv ->
                new ArrayList<>(java.util.Collections.nCopies(inv.<List<String>>getArgument(0).size(), null)));
        when(narrator.promptAsset(anyString())).thenAnswer(inv -> Map.of("type", "audio", "prompt", inv.getArgument(0)));
        when(slides.stepFrame(any(), any(), anyInt(), anyInt(), any(), anyList(), anyList())).thenReturn(Map.of("type", "frame"));
        when(themeSelector.select(any(), any(), any(), any(), anyList(), anyMap(), anyMap())).thenReturn(new VideoDesign(
                new VideoTheme("p", "d", "#fff", "#fee", "#f00", "#fc0", "#000"), List.of("bowl", "oven")));
        when(slides.intro(any(), any(), any(), any(), anyList(), anyDouble())).thenReturn(Map.of("type", "html"));
        when(renderRepository.save(any())).thenAnswer(inv -> {
            RecipeVideoRender render = inv.getArgument(0);
            if (render.getId() == null) render.setId(UUID.randomUUID());
            renders.put(render.getId(), render);
            return render;
        });
        when(renderRepository.findById(any())).thenAnswer(inv -> Optional.ofNullable(renders.get(inv.<UUID>getArgument(0))));
        when(renderRepository.existsByIdAndStatus(any(), anyString())).thenAnswer(inv ->
                inv.getArgument(1).equals(renders.get(inv.<UUID>getArgument(0)).getStatus()));
        when(renderRepository.finishPlanning(any(), any())).thenAnswer(inv -> {
            RecipeVideoRender render = renders.get(inv.<UUID>getArgument(0));
            if (!"PLANNING".equals(render.getStatus())) return 0;
            render.setStatus("GENERATING_CLIPS");
            render.setDesignJson(inv.getArgument(1));
            return 1;
        });
        when(renderRepository.failPlanning(any(), any(), any(), any())).thenAnswer(inv -> {
            RecipeVideoRender render = renders.get(inv.<UUID>getArgument(0));
            if (!"PLANNING".equals(render.getStatus())) return 0;
            render.setStatus("FAILED");
            render.setErrorCode(inv.getArgument(1));
            render.setErrorMessage(inv.getArgument(2));
            return 1;
        });
        when(renderRepository.failProcessing(any(), any(), any(), any())).thenAnswer(inv -> {
            RecipeVideoRender render = renders.get(inv.<UUID>getArgument(0));
            if (render == null || !"PROCESSING".equals(render.getStatus())) return 0;
            render.setStatus("FAILED");
            render.setErrorCode(inv.getArgument(1));
            render.setErrorMessage(inv.getArgument(2));
            render.setCompletedAt(inv.getArgument(3));
            return 1;
        });
        when(recipeRepository.findByIdForUpdate(any())).thenAnswer(inv -> recipeRepository.findById(inv.getArgument(0)));
        doAnswer(inv -> jobs.add(inv.getArgument(0))).when(jobDispatcher).dispatch(any());
        when(mediaRepository.save(any())).thenAnswer(inv -> {
            Media media = inv.getArgument(0);
            if (media.getId() == null) media.setId(UUID.randomUUID());
            return media;
        });
        when(storageService.publicUrl(anyString())).thenAnswer(inv -> "https://cdn.example.com/" + inv.getArgument(0));
        TestAuth.beginTx();
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private void fullRecipe() {
        recipe = Recipe.builder().id(UUID.randomUUID()).title("Bánh flan").description("Mềm mịn")
                .difficulty(DifficultyEnum.EASY).prepTimeMinutes(10).cookTimeMinutes(30).servings(4)
                .user(User.builder().userId(owner).build()).build();
        RecipeIngredient egg = RecipeIngredient.builder().ingredient(Ingredient.builder().name("Trứng").build())
                .quantity(new BigDecimal("4")).unit(MeasurementUnit.builder().name("quả").build()).build();
        RecipeTool pot = RecipeTool.builder().tool(Tool.builder().name("Nồi").build()).quantity(BigDecimal.ONE).build();
        RecipeStep s1 = RecipeStep.builder().stepNumber(1).instruction("Đánh trứng").recipeStepType(RecipeStepType.PREPARATION)
                .durationMinutes(10).build();
        RecipeStep s2 = RecipeStep.builder().stepNumber(2).instruction("Hấp ở 100°C").recipeStepType(RecipeStepType.COOKING)
                .durationMinutes(30).build();
        recipe.setIngredients(List.of(egg));
        recipe.setTools(List.of(pot));
        recipe.setSteps(List.of(s1, s2));
        recipe.setImages(List.of(RecipeImage.builder().sortOrder(1).media(Media.builder().type(MediaType.IMAGE)
                .status(MediaStatus.ATTACHED).url("https://cdn/a.jpg").build()).build()));
        when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.of(recipe));
    }

    private void emptyRecipe() {
        recipe = Recipe.builder().id(UUID.randomUUID()).title("Trà").user(User.builder().userId(owner).build()).build();
        when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.of(recipe));
    }

    private CreateRecipeVideoRequest request(UUID recipeId) {
        CreateRecipeVideoRequest request = new CreateRecipeVideoRequest();
        request.setRecipeId(recipeId);
        return request;
    }

    /** Requests the video and runs its background planning. */
    private RecipeVideoRender createAndPlan() {
        RecipeVideoRenderResponse response = service.createVideo(request(recipe.getId()));
        assertThat(response.getStatus()).isEqualTo("PLANNING");
        assertThat(response.getRenderId()).isNull();
        jobs.forEach(Runnable::run);
        return renders.get(response.getId());
    }

    /** As {@link #createAndPlan}, then sends it as the poller does once the clips are ready. */
    private RecipeVideoRender createAndSend() {
        RecipeVideoRender render = createAndPlan();
        when(clipLibrary.settled(anyList())).thenReturn(true);
        service.continueRender(render.getId());
        return render;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(code));
    }

    private static void assertStatus(ThrowingCallable call, HttpStatus status, String reason) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class).satisfies(e -> {
            assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(status.value());
            assertThat(((ResponseStatusException) e).getReason()).isEqualTo(reason);
        });
    }

    // UTCID01
    @Test
    void createVideo_ownerWithFullRecipe_shouldStartRenderWithAllSlides() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenReturn("r-1");
        RecipeVideoRender render = createAndSend();
        assertThat(render.getRenderId()).isEqualTo("r-1");
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        assertThat(render.getUserId()).isEqualTo(owner);
        assertThat(render.getRecipeId()).isEqualTo(recipe.getId());
        verify(slides).intro(any(), any(), any(), any(), anyList(), anyDouble());
        verify(slides).overview(any(), any(), any(), any(), any(), anyInt());
        verify(slides, times(2)).list(any(), any(), any(), any(), anyList(), any());
        verify(slides, times(2)).step(any(), any(), anyInt(), anyInt(), any(), anyList(), anyList(), anyList(), any(), any());
        verify(slides).outro(any(), any());
    }

    // UTCID02
    @Test
    void createVideo_adminForOthersRecipe_shouldStartRender() {
        fullRecipe();
        TestAuth.login(other, "ROLE_ADMIN");
        when(shotstackService.createRender(any())).thenReturn("r-2");
        RecipeVideoRender render = createAndSend();
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        assertThat(render.getUserId()).isEqualTo(other);
        verify(slides, times(2)).list(any(), any(), any(), any(), anyList(), any());
    }

    // UTCID03
    @Test
    void createVideo_recipeWithoutStepsOrLists_shouldRenderOnlyBaseSlides() {
        emptyRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenReturn("r-3");
        assertThat(createAndSend().getStatus()).isEqualTo("PROCESSING");
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        Map<String, Object> timeline = (Map<String, Object>) edit.getValue().get("timeline");
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) timeline.get("tracks");
        assertThat((List<?>) tracks.get(0).get("clips")).hasSize(3);
        verify(slides, never()).list(any(), any(), any(), any(), anyList(), any());
        verify(slides, never()).step(any(), any(), anyInt(), anyInt(), any(), anyList(), anyList(), anyList(), any(), any());
    }

    // UTCID04
    @Test
    void createVideo_recipeNotFound_shouldThrowNotFound() {
        TestAuth.login(owner, "ROLE_CUSTOMER");
        assertCode(() -> service.createVideo(request(UUID.randomUUID())), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(renderRepository, never()).save(any());
    }

    // UTCID05
    @Test
    void createVideo_notOwner_shouldThrowForbidden() {
        fullRecipe();
        TestAuth.login(other, "ROLE_STAFF");
        assertCode(() -> service.createVideo(request(recipe.getId())), VideoRenderErrorCode.VIDEO_RENDER_ACCESS_DENIED);
        verify(renderRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void createVideo_renderAlreadyInProgress_shouldThrowConflict() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(renderRepository.existsByRecipeIdAndStatusIn(eq(recipe.getId()), anyCollection())).thenReturn(true);
        assertCode(() -> service.createVideo(request(recipe.getId())), VideoRenderErrorCode.VIDEO_RENDER_IN_PROGRESS);
        verify(shotstackService, never()).createRender(any());
        verify(renderRepository, never()).save(any());
    }

    // UTCID07
    @Test
    void createVideo_shotstackNotConfigured_shouldFailRenderAndNotify() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured"));
        RecipeVideoRender render = createAndSend();
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Shotstack API key is not configured");
        assertThat(render.getErrorCode()).isEqualTo("RENDER_FAILED");
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    // UTCID08
    @Test
    void createVideo_shotstackRequestFails_shouldFailRenderAndNotify() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack render request failed"));
        RecipeVideoRender render = createAndSend();
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Shotstack render request failed");
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    // UTCID09
    @Test
    void createVideo_noRenderIdReturned_shouldFailRenderAndNotify() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack did not return a render ID"));
        RecipeVideoRender render = createAndSend();
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Shotstack did not return a render ID");
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    private RecipeVideoRender processing(UUID recipeId) {
        RecipeVideoRender render = RecipeVideoRender.builder().id(UUID.randomUUID()).recipeId(recipeId).userId(owner)
                .renderId("r-1").status("PROCESSING").build();
        when(renderRepository.findFirstByRecipeIdAndStatusIn(eq(recipeId), anyCollection())).thenReturn(Optional.of(render));
        return render;
    }

    // UTCID01
    @Test
    void getLatestRender_failedRender_shouldReturnStatusAndError() {
        UUID recipeId = UUID.randomUUID();
        when(renderRepository.findFirstByRecipeIdOrderByCreatedAtDesc(recipeId)).thenReturn(Optional.of(
                RecipeVideoRender.builder().recipeId(recipeId).renderId("pending-1").status("FAILED").errorMessage("no credits").build()));
        RecipeVideoRenderResponse response = service.getLatestRender(recipeId);
        assertThat(response.getStatus()).isEqualTo("FAILED");
        assertThat(response.getErrorMessage()).isEqualTo("no credits");
        assertThat(response.getRenderId()).isNull();
    }

    // UTCID01
    @Test
    void getLatestRender_waitingForClips_shouldTellHowManyAreFinished() {
        RecipeVideoRender render = createWaitingRender();
        when(renderRepository.findFirstByRecipeIdOrderByCreatedAtDesc(recipe.getId())).thenReturn(Optional.of(render));
        when(clipLibrary.progress(anyList())).thenReturn(new VideoClipLibrary.Progress(5, 6));
        RecipeVideoRenderResponse response = service.getLatestRender(recipe.getId());
        assertThat(response.getClipsFinished()).isEqualTo(5);
        assertThat(response.getClipsTotal()).isEqualTo(6);
        render.setStatus("PROCESSING");
        assertThat(service.getLatestRender(recipe.getId()).getClipsTotal()).isNull();
    }

    // UTCID02
    @Test
    void createVideo_aiScriptFails_shouldStopBeforeSpendingAndTellTheUser() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(scriptWriter.write(any())).thenThrow(
                com.manhnv.capstonebakerai.videorender.service.VideoStoppedException.scriptFailed(null));
        RecipeVideoRender render = createAndPlan();
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).contains("AI viết kịch bản");
        assertThat(render.getErrorCode()).isEqualTo("SCRIPT_GENERATION_FAILED");
        verify(narrator, never()).speak(anyList(), any());
        verify(clipLibrary, never()).request(anyList(), any());
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"),
                org.mockito.ArgumentMatchers.contains("AI viết kịch bản"), any(), any());
    }

    // UTCID02
    @Test
    void getLatestRender_neverRequested_shouldThrowNotFound() {
        assertCode(() -> service.getLatestRender(UUID.randomUUID()), VideoRenderErrorCode.VIDEO_RENDER_NOT_FOUND);
    }

    // UTCID01
    @Test
    void cancelProcessingRender_owner_shouldMarkRenderFailed() {
        fullRecipe();
        RecipeVideoRender render = processing(recipe.getId());
        TestAuth.login(owner, "ROLE_CUSTOMER");
        RecipeVideoRenderResponse response = service.cancelProcessingRender(recipe.getId());
        assertThat(response.getStatus()).isEqualTo("FAILED");
        assertThat(response.getErrorCode()).isEqualTo("CANCELLED_BY_USER");
        assertThat(render.getErrorMessage()).isEqualTo("Cancelled by user");
        assertThat(render.getCompletedAt()).isNotNull();
    }

    // UTCID02
    @Test
    void cancelProcessingRender_admin_shouldMarkRenderFailed() {
        fullRecipe();
        RecipeVideoRender render = processing(recipe.getId());
        TestAuth.login(other, "ROLE_ADMIN");
        assertThat(service.cancelProcessingRender(recipe.getId()).getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Cancelled by user");
    }

    // UTCID03
    @Test
    void cancelProcessingRender_recipeNotFound_shouldThrowNotFound() {
        TestAuth.login(owner, "ROLE_CUSTOMER");
        assertCode(() -> service.cancelProcessingRender(UUID.randomUUID()), RecipeErrorCode.RECIPE_NOT_FOUND);
        verify(renderRepository, never()).save(any());
    }

    // UTCID04
    @Test
    void cancelProcessingRender_notOwner_shouldThrowForbidden() {
        fullRecipe();
        RecipeVideoRender render = processing(recipe.getId());
        TestAuth.login(other, "ROLE_CUSTOMER");
        assertCode(() -> service.cancelProcessingRender(recipe.getId()), VideoRenderErrorCode.VIDEO_RENDER_ACCESS_DENIED);
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
    }

    // UTCID05
    @Test
    void cancelProcessingRender_noRenderInProgress_shouldThrowNotFound() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        assertCode(() -> service.cancelProcessingRender(recipe.getId()), VideoRenderErrorCode.VIDEO_RENDER_NOT_FOUND);
        verify(renderRepository, never()).save(any());
    }

    private Media oldVideo;

    private RecipeVideoRender renderFor(String status, UUID userId, boolean hasOldVideo) {
        fullRecipe();
        if (hasOldVideo) {
            oldVideo = Media.builder().id(UUID.randomUUID()).type(MediaType.VIDEO).status(MediaStatus.ATTACHED).url("https://cdn/old.mp4").build();
            recipe.setMedia(oldVideo);
        }
        RecipeVideoRender render = RecipeVideoRender.builder().id(UUID.randomUUID()).recipeId(recipe.getId()).userId(userId)
                .renderId("r-1").status(status).build();
        when(renderRepository.findByRenderId("r-1")).thenReturn(Optional.of(render));
        when(renderRepository.findById(render.getId())).thenReturn(Optional.of(render));
        when(shotstackService.downloadOutput(anyString())).thenReturn(new byte[]{1, 2, 3});
        return render;
    }

    private void assertAttached(RecipeVideoRender render) {
        assertThat(recipe.getMedia()).isNotNull();
        assertThat(recipe.getMedia().getStatus()).isEqualTo(MediaStatus.ATTACHED);
        assertThat(recipe.getMedia().getType()).isEqualTo(MediaType.VIDEO);
        assertThat(render.getStatus()).isEqualTo("DONE");
        assertThat(render.getVideoUrl()).startsWith("https://cdn.example.com/media/videos/");
        assertThat(render.getCompletedAt()).isNotNull();
        verify(storageService).upload(eq(R2BucketType.PUBLIC), startsWith("media/videos/"), any(), eq("video/mp4"));
    }

    // UTCID01
    @Test
    void handleRenderResult_done_shouldAttachVideoAndNotifyOwner() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertAttached(render);
        assertThat(oldVideo.getStatus()).isEqualTo(MediaStatus.DELETING);
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(oldVideo.getId());
        verify(notificationService).create(eq(owner), eq("Video AI đã sẵn sàng"), anyString(), eq(NotificationRefType.RECIPE_VIDEO), eq(recipe.getId()));
    }

    // UTCID02
    @Test
    void handleRenderResult_uppercaseDone_shouldAttachVideo() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "DONE", "https://shotstack/out.mp4", null));
        assertAttached(render);
        assertThat(oldVideo.getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(notificationService).create(eq(owner), eq("Video AI đã sẵn sàng"), anyString(), any(), any());
    }

    // UTCID03
    @Test
    void handleRenderResult_alreadyDone_shouldBeIgnored() {
        RecipeVideoRender render = renderFor("DONE", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertThat(recipe.getMedia()).isSameAs(oldVideo);
        verify(shotstackService, never()).downloadOutput(any());
        verify(renderRepository, never()).save(any());
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
        assertThat(render.getStatus()).isEqualTo("DONE");
    }

    // UTCID04
    @Test
    void handleRenderResult_failed_shouldTruncateErrorAndNotifyOwner() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "failed", null, "x".repeat(3000)));
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).hasSize(2000);
        assertThat(render.getCompletedAt()).isNotNull();
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), eq(NotificationRefType.RECIPE_VIDEO), eq(recipe.getId()));
    }

    // UTCID05
    @Test
    void handleRenderResult_stillRendering_shouldKeepProcessing() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "rendering", null, null));
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        verify(shotstackService, never()).downloadOutput(any());
        verify(renderRepository, never()).save(any());
    }

    // UTCID06
    @Test
    void handleRenderResult_noOldVideo_shouldAttachWithoutCleanup() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, false);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertAttached(render);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
        verify(notificationService).create(eq(owner), eq("Video AI đã sẵn sàng"), anyString(), any(), any());
    }

    // UTCID07
    @Test
    void handleRenderResult_noUserId_shouldAttachWithoutNotification() {
        RecipeVideoRender render = renderFor("PROCESSING", null, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertAttached(render);
        assertThat(oldVideo.getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    // UTCID08
    @Test
    void handleRenderResult_renderNotFound_shouldThrowNotFound() {
        assertStatus(() -> service.handleRenderResult(new ShotstackRenderVerifiedEvent("missing", "done", "https://x", null)),
                HttpStatus.NOT_FOUND, "Render not found");
    }

    // UTCID09
    @Test
    void handleRenderResult_recipeDeleted_shouldDeleteUploadAndThrowNotFound() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.empty());
        assertStatus(() -> service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null)),
                HttpStatus.NOT_FOUND, "Recipe not found");
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storageService).upload(eq(R2BucketType.PUBLIC), key.capture(), any(), eq("video/mp4"));
        verify(storageService).delete(R2BucketType.PUBLIC, key.getValue());
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
    }

    // UTCID10
    @Test
    void handleRenderResult_doneWithoutUrl_shouldBeIgnored() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", null, null));
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        verify(shotstackService, never()).downloadOutput(any());
        verify(renderRepository, never()).save(any());
        assertThat(new ArrayList<>(List.of(recipe.getMedia()))).containsExactly(oldVideo);
    }

    // ------------------------------------------------------------ AI action clips

    private void clipDesign() {
        when(clipLibrary.enabled()).thenReturn(true);
        when(themeSelector.select(any(), any(), any(), any(), anyList(), anyMap(), anyMap())).thenReturn(new VideoDesign(
                new VideoTheme("p", "d", "#fff", "#fee", "#f00", "#fc0", "#000"), List.of("bowl", "oven"),
                List.of(List.of(new VideoDesign.StepAction("whisk_eggs", "hands whisking eggs")), List.of())));
    }

    // UTCID01
    @Test
    void createVideo_describedDish_shouldBeRememberedForLaterVideos() {
        fullRecipe();
        com.manhnv.capstonebakerai.videorender.composer.DishLook dish =
                new com.manhnv.capstonebakerai.videorender.composer.DishLook("flan", "custard", "caramel flan", "round tin");
        when(clipLibrary.enabled()).thenReturn(true);
        when(themeSelector.select(any(), any(), any(), any(), anyList(), anyMap(), anyMap())).thenReturn(new VideoDesign(
                new VideoTheme("p", "d", "#fff", "#fee", "#f00", "#fc0", "#000"), List.of("bowl", "oven"),
                List.of(List.of(new VideoDesign.StepAction("flan_steam", "steaming. Dish appearance: custard")), List.of()), dish));
        TestAuth.login(owner, "ROLE_CUSTOMER");
        createAndPlan();
        verify(clipLibrary).rememberDish(dish);
    }

    private RecipeVideoRender createWaitingRender() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(clipLibrary.request(anyList(), any())).thenReturn(false);
        RecipeVideoRender render = createAndPlan();
        assertThat(render.getStatus()).isEqualTo("GENERATING_CLIPS");
        render.setCreatedAt(java.time.Instant.now());
        return render;
    }

    // UTCID10
    @Test
    void createVideo_clipsNotReady_shouldSaveWaitingRenderAndRequestClips() {
        RecipeVideoRender render = createWaitingRender();
        verify(shotstackService, never()).createRender(any());
        assertThat(render.getRenderId()).startsWith("pending-");
        assertThat(render.getDesignJson()).contains("whisk_eggs");
        ArgumentCaptor<List<VideoClipLibrary.ClipNeed>> needs = ArgumentCaptor.forClass(List.class);
        verify(clipLibrary).request(needs.capture(), any());
        assertThat(needs.getValue()).containsExactly(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1, 3));
    }

    // UTCID11
    @Test
    void createVideo_clipsReady_shouldUseClipForStepWithAction() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(clipLibrary.request(anyList(), any())).thenReturn(true);
        when(clipLibrary.readyClips(anyCollection())).thenReturn(Map.of("whisk_eggs", Map.of(0, ready("https://cdn/w0.mp4"), 1, ready("https://cdn/w1.mp4"))));
        when(shotstackService.createRender(any())).thenReturn("r-11");
        assertThat(createAndSend().getStatus()).isEqualTo("PROCESSING");

        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        // AI clips, the frame under them, voices.
        assertThat(tracks).hasSize(3);
        // intro, overview, tools, ingredients, step 1 (AI clip), step 2 (slide), outro: one voice each
        List<Map<String, Object>> visuals = (List<Map<String, Object>>) tracks.get(0).get("clips");
        List<Map<String, Object>> voices = (List<Map<String, Object>>) tracks.getLast().get("clips");
        assertThat(voices).hasSize(7);
        assertThat(sources(visuals, voices)).containsExactly(null, null, null, null, "https://cdn/w0.mp4", null, null);
        Map<String, Object> clip = visualAt(visuals, voices.get(4).get("start"));
        Map<String, Object> asset = (Map<String, Object>) clip.get("asset");
        // The step's ~4 s segment is shorter than the clip: shown once at the normal speed, cut at its end.
        assertThat(asset).containsEntry("type", "video").containsEntry("src", "https://cdn/w0.mp4").containsEntry("speed", 0.8);
        assertThat(clip).containsEntry("width", 1152).containsEntry("height", 648).containsKey("offset");
        assertThat(visuals).filteredOn(c -> c.get("asset") != null
                        && "video".equals(((Map<String, Object>) c.get("asset")).get("type")))
                .hasSize(1);
        // Two short steps make a short video: it is not stretched.
        assertThat(videoSeconds(visuals)).isLessThan(60.0);
        // Step 1 has a clip: no slide for it. Step 2 has none: it keeps its slide.
        verify(slides, never()).step(any(), any(), eq(1), eq(2), any(), anyList(), anyList(), anyList(), any(), any());
        verify(slides).step(any(), any(), eq(2), eq(2), any(), anyList(), anyList(), anyList(), any(), any());
    }

    // UTCID01
    @Test
    void continueRender_clipsSettled_shouldStartRender() {
        RecipeVideoRender render = createWaitingRender();
        TestAuth.reset();
        TestAuth.beginTx();
        when(clipLibrary.settled(anyList())).thenReturn(true);
        when(shotstackService.createRender(any())).thenReturn("r-c1");
        service.continueRender(render.getId());
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        assertThat(render.getRenderId()).isEqualTo("r-c1");
    }

    // UTCID02
    @Test
    void continueRender_clipsNotSettled_shouldKeepWaiting() {
        RecipeVideoRender render = createWaitingRender();
        when(clipLibrary.settled(anyList())).thenReturn(false);
        service.continueRender(render.getId());
        assertThat(render.getStatus()).isEqualTo("GENERATING_CLIPS");
        verify(shotstackService, never()).createRender(any());
    }

    // UTCID03
    @Test
    void continueRender_waitedTooLong_shouldStartRenderAnyway() {
        RecipeVideoRender render = createWaitingRender();
        when(clipLibrary.settled(anyList())).thenReturn(false);
        render.setCreatedAt(java.time.Instant.now().minus(java.time.Duration.ofHours(2)));
        when(shotstackService.createRender(any())).thenReturn("r-c3");
        service.continueRender(render.getId());
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
    }

    // UTCID04
    @Test
    void continueRender_shotstackFails_shouldMarkFailedAndNotify() {
        RecipeVideoRender render = createWaitingRender();
        when(clipLibrary.settled(anyList())).thenReturn(true);
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack render request failed"));
        service.continueRender(render.getId());
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Shotstack render request failed");
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    // UTCID05
    @Test
    void continueRender_renderNotWaiting_shouldDoNothing() {
        RecipeVideoRender render = createWaitingRender();
        render.setStatus("FAILED");
        service.continueRender(render.getId());
        verify(clipLibrary, never()).settled(anyList());
        verify(shotstackService, never()).createRender(any());
    }

    // UTCID06
    @Test
    void cancelProcessingRender_waitingForClips_shouldStopLaterContinue() {
        RecipeVideoRender render = createWaitingRender();
        when(renderRepository.findFirstByRecipeIdAndStatusIn(eq(recipe.getId()), anyCollection())).thenReturn(Optional.of(render));
        assertThat(service.cancelProcessingRender(recipe.getId()).getStatus()).isEqualTo("FAILED");
        when(clipLibrary.settled(anyList())).thenReturn(true);
        service.continueRender(render.getId());
        verify(shotstackService, never()).createRender(any());
    }

    private void twoActionStep() {
        fullRecipe();
        recipe.getSteps().get(0).setInstruction("Thịt bò thái lát mỏng, ướp với một phần muối và tiêu, để yên mười phút cho thấm đều. "
                + "Cà chua rửa sạch thái múi cau, để riêng ra đĩa cho ráo nước trước khi nấu.");
        when(clipLibrary.enabled()).thenReturn(true);
        when(themeSelector.select(any(), any(), any(), any(), anyList(), anyMap(), anyMap())).thenReturn(new VideoDesign(
                new VideoTheme("p", "d", "#fff", "#fee", "#f00", "#fc0", "#000"), List.of("knife", "pan"),
                List.of(List.of(new VideoDesign.StepAction("slice_beef", "slicing raw beef"),
                        new VideoDesign.StepAction("cut_tomato_wedges", "cutting tomatoes into wedges")), List.of())));
        TestAuth.login(owner, "ROLE_CUSTOMER");
    }

    // UTCID12
    @Test
    void createVideo_stepWithTwoActions_shouldRequestOneClipEach() {
        twoActionStep();
        when(clipLibrary.request(anyList(), any())).thenReturn(false);
        RecipeVideoRender render = createAndPlan();
        ArgumentCaptor<List<VideoClipLibrary.ClipNeed>> needs = ArgumentCaptor.forClass(List.class);
        verify(clipLibrary).request(needs.capture(), any());
        assertThat(needs.getValue()).extracting(VideoClipLibrary.ClipNeed::code).containsExactly("slice_beef", "cut_tomato_wedges");
        assertThat(needs.getValue()).extracting(VideoClipLibrary.ClipNeed::variants).containsOnly(1);
        // The script writer is told what each line shows.
        ArgumentCaptor<VideoScriptWriter.ScriptInput> input = ArgumentCaptor.forClass(VideoScriptWriter.ScriptInput.class);
        verify(scriptWriter).write(input.capture());
        assertThat(input.getValue().steps().get(0).shown()).containsExactly("slicing raw beef", "cutting tomatoes into wedges");
        assertThat(input.getValue().steps().get(1).shown()).isEmpty();
    }

    private void eggAndChocolateStep() {
        fullRecipe();
        recipe.getSteps().get(0).setInstruction("Đập trứng, cho socola vào");
        when(clipLibrary.enabled()).thenReturn(true);
        when(themeSelector.select(any(), any(), any(), any(), anyList(), anyMap(), anyMap())).thenReturn(new VideoDesign(
                new VideoTheme("p", "d", "#fff", "#fee", "#f00", "#fc0", "#000"), List.of("bowl", "oven"),
                List.of(List.of(new VideoDesign.StepAction("crack_eggs", "cracking eggs into a bowl"),
                        new VideoDesign.StepAction("add_chocolate", "adding chocolate to the eggs")), List.of())));
        when(clipLibrary.readyClips(anyCollection())).thenReturn(Map.of(
                "crack_eggs", Map.of(0, ready("https://cdn/egg.mp4")), "add_chocolate", Map.of(0, ready("https://cdn/choco.mp4"))));
        when(shotstackService.createRender(any())).thenReturn("r-egg");
        TestAuth.login(owner, "ROLE_CUSTOMER");
    }

    private List<Map<String, Object>> sentTrack(boolean first) {
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        return (List<Map<String, Object>>) (first ? tracks.getFirst() : tracks.getLast()).get("clips");
    }

    private static Object source(Map<String, Object> clip) {
        return clip.get("asset") == null ? null : ((Map<String, Object>) clip.get("asset")).get("src");
    }

    // UTCID21
    @Test
    void createVideo_shortStepWithTwoActions_shouldStillShowBothForTheSameTime() {
        eggAndChocolateStep();
        createAndSend();
        // Too short to be cut into two lines: both actions share the only one.
        List<Map<String, Object>> clips = sentTrack(true).stream().filter(c -> source(c) != null).toList();
        assertThat(clips).extracting(RecipeVideoServiceImplUnitTest::source)
                .containsExactly("https://cdn/egg.mp4", "https://cdn/choco.mp4");
        assertThat((double) clips.get(0).get("length")).isGreaterThanOrEqualTo(3)
                .isCloseTo((double) clips.get(1).get("length"), org.assertj.core.data.Offset.offset(0.02));
    }

    // UTCID22
    @Test
    void createVideo_scriptLinePerAction_shouldShowEachActionWithItsOwnLine() {
        eggAndChocolateStep();
        VideoScript.Line slide = new VideoScript.Line("Một câu thoại.", 5);
        // The seconds asked for a step with clips are not used: it lasts as long as its voice.
        when(scriptWriter.write(any())).thenReturn(new VideoScript(slide, slide, slide, slide, List.of(
                List.of(new VideoScript.Line("Bước 1, đập trứng vào một chiếc bát thật sạch và khô ráo.", 20),
                        new VideoScript.Line("Tiếp theo, cho socola đã bẻ nhỏ vào bát trứng.", 20)),
                List.of(new VideoScript.Line("Bước 2, hấp.", 6))), slide));
        createAndSend();
        List<Map<String, Object>> voices = sentTrack(false);
        List<Object> prompts = voices.stream().map(v -> ((Map<String, Object>) v.get("asset")).get("prompt")).toList();
        assertThat((String) prompts.get(5)).contains("socola");
        List<Map<String, Object>> visuals = sentTrack(true);
        assertThat(sources(visuals, voices).subList(4, 6)).containsExactly("https://cdn/egg.mp4", "https://cdn/choco.mp4");
        assertThat((double) voices.get(6).get("start") - (double) voices.get(4).get("start")).isLessThan(10);
    }

    // UTCID23
    @Test
    void planRender_libraryClipTooShortForItsLine_shouldRequestAnotherAngle() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(clipLibrary.lengths(anyCollection())).thenReturn(Map.of("whisk_eggs", Map.of(0, 5)));
        when(narrator.speak(anyList(), any())).thenAnswer(inv -> inv.<List<String>>getArgument(0).stream()
                .map(text -> new VideoNarrator.Voice("https://cdn/voice.mp3", 11.5)).toList());
        createAndPlan();
        ArgumentCaptor<List<VideoClipLibrary.ClipNeed>> needs = ArgumentCaptor.forClass(List.class);
        verify(clipLibrary).request(needs.capture(), any());
        // 12 s on screen; the 5 s clip fills 7.1 s at 0.7x, a new 4 s angle the rest.
        assertThat(needs.getValue()).containsExactly(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 2, 4));
    }

    // UTCID01
    @Test
    void lineActions_fewerLinesThanActions_shouldShareLinesWithoutLosingAny() {
        assertThat(RecipeVideoServiceImpl.lineActions(3, 3)).containsExactly(List.of(0), List.of(1), List.of(2));
        assertThat(RecipeVideoServiceImpl.lineActions(5, 2)).containsExactly(List.of(0, 1, 2), List.of(3, 4));
        assertThat(RecipeVideoServiceImpl.lineActions(2, 1)).containsExactly(List.of(0, 1));
        assertThat(RecipeVideoServiceImpl.lineActions(0, 1)).containsExactly(List.of());
    }

    // UTCID13
    @Test
    void createVideo_someClipsMissing_shouldShowAnotherClipOfTheStep() {
        twoActionStep();
        when(clipLibrary.request(anyList(), any())).thenReturn(true);
        when(clipLibrary.readyClips(anyCollection())).thenReturn(Map.of("slice_beef", Map.of(0, ready("https://cdn/b0.mp4"))));
        when(slides.step(any(), any(), anyInt(), anyInt(), any(), anyList(), anyList(), anyList(), any(), any()))
                .thenReturn(Map.of("type", "html5"));
        when(shotstackService.createRender(any())).thenReturn("r-13");
        createAndSend();

        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        List<Map<String, Object>> visuals = (List<Map<String, Object>>) tracks.get(0).get("clips");
        List<Map<String, Object>> voices = (List<Map<String, Object>>) tracks.getLast().get("clips");
        // The tomato clip is missing: the step keeps showing its other clip, not its slide.
        assertThat(sources(visuals, voices).subList(4, 6)).containsExactly("https://cdn/b0.mp4", "https://cdn/b0.mp4");
        verify(slides, never()).step(any(), any(), eq(1), eq(2), any(), anyList(), anyList(), anyList(), any(), any());
    }

    // ------------------------------------------------------------ AI script and timing

    /** The visual that starts with each voice segment: its clip URL, null for a slide. */
    private static List<Object> sources(List<Map<String, Object>> visuals, List<Map<String, Object>> voices) {
        return voices.stream().map(voice -> {
            Map<String, Object> asset = (Map<String, Object>) visualAt(visuals, voice.get("start")).get("asset");
            return asset == null ? null : asset.get("src");
        }).toList();
    }

    private static Map<String, Object> visualAt(List<Map<String, Object>> visuals, Object start) {
        return visuals.stream().filter(v -> v.get("start").equals(start)).findFirst().orElseThrow();
    }

    private static VideoClipLibrary.ReadyClip ready(String url) {
        return new VideoClipLibrary.ReadyClip(url, 5);
    }

    // UTCID15
    @Test
    void createVideo_longScriptLine_shouldGenerateClipAsLongAsItsVoice() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        VideoScript.Line slide = new VideoScript.Line("Một câu thoại.", 10);
        when(scriptWriter.write(any())).thenReturn(new VideoScript(slide, slide, slide, slide,
                List.of(List.of(new VideoScript.Line("Bước 1, đánh trứng thật lâu cho bông. " + "x".repeat(77), 30)),
                        List.of(new VideoScript.Line("Bước 2, hấp.", 6))), slide));
        when(clipLibrary.request(anyList(), any())).thenReturn(false);
        RecipeVideoRender render = createAndPlan();
        ArgumentCaptor<List<VideoClipLibrary.ClipNeed>> needs = ArgumentCaptor.forClass(List.class);
        verify(clipLibrary).request(needs.capture(), any());
        // 115 characters take 9 s to say, at 0.8x playback: a 7 s clip. The 30 s asked are not used.
        assertThat(needs.getValue()).containsExactly(new VideoClipLibrary.ClipNeed("whisk_eggs", "hands whisking eggs", 1, 7));
        assertThat(render.getDesignJson()).contains("\"seconds\":7");
    }

    // UTCID16
    @Test
    void createVideo_longerClip_shouldPlayItOncePerSegment() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(clipLibrary.request(anyList(), any())).thenReturn(true);
        when(clipLibrary.readyClips(anyCollection())).thenReturn(Map.of("whisk_eggs",
                Map.of(0, new VideoClipLibrary.ReadyClip("https://cdn/w0.mp4", 15))));
        when(shotstackService.createRender(any())).thenReturn("r-16");
        createAndSend();
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        List<Map<String, Object>> visuals = (List<Map<String, Object>>) tracks.get(0).get("clips");
        // A 15 s clip at 0.8x lasts 18.75 s, longer than the segment: shown once, cut at the segment end.
        assertThat(visuals).filteredOn(c -> c.get("asset") != null
                && "video".equals(((Map<String, Object>) c.get("asset")).get("type"))).hasSize(1);
    }

    // UTCID01
    @Test
    void clipSpeed_clipLongEnough_shouldKeepNormalSpeed() {
        // A 5 s clip at 0.8x lasts 6.25 s: enough for a 6 s segment (cut at its end).
        assertThat(RecipeVideoServiceImpl.clipSpeed(5, 6, 0.8, 0.5)).isEqualTo(0.8);
        assertThat(RecipeVideoServiceImpl.clipSpeed(10, 4, 0.8, 0.5)).isEqualTo(0.8);
    }

    // UTCID02
    @Test
    void clipSpeed_clipShorterThanSegment_shouldSlowDownToFillIt() {
        // A reused 5 s clip under an 8 s line: 0.625x, it ends exactly with the segment.
        assertThat(RecipeVideoServiceImpl.clipSpeed(5, 8, 0.8, 0.5)).isEqualTo(0.625);
    }

    // UTCID03
    @Test
    void clipSpeed_tooSlowNeeded_shouldStopAtMinimumSpeed() {
        // 5 s for 20 s would need 0.25x: kept at 0.5x (10 s), the clip then plays again.
        assertThat(RecipeVideoServiceImpl.clipSpeed(5, 20, 0.8, 0.5)).isEqualTo(0.5);
        assertThat(RecipeVideoServiceImpl.clipSpeed(0, 20, 0.8, 0.5)).isEqualTo(0.8);
    }

    private static double videoSeconds(List<Map<String, Object>> visuals) {
        return visuals.stream().mapToDouble(v -> (double) v.get("start") + (double) v.get("length")).max().orElse(0);
    }

    // UTCID14
    @Test
    void createVideo_partialAiScript_shouldUseScriptLinesAndTemplateForRest() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        VideoScript.Line ok = new VideoScript.Line("Một câu thoại do AI viết.", 20);
        when(scriptWriter.write(any())).thenReturn(new VideoScript(
                new VideoScript.Line("Xin chào, hôm nay mình làm bánh flan mềm mịn.", 20), ok, ok, ok,
                java.util.Arrays.asList(List.of(new VideoScript.Line("Bước 1, đánh trứng thật đều tay.", 30)), null),
                null));
        when(shotstackService.createRender(any())).thenReturn("r-14");
        createAndSend();

        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        List<Map<String, Object>> voices = (List<Map<String, Object>>) tracks.getLast().get("clips");
        List<Object> prompts = voices.stream().map(v -> ((Map<String, Object>) v.get("asset")).get("prompt")).toList();
        // The script's lines; step 2 and the outro were left out, so they keep the template narration.
        assertThat(prompts.get(0)).isEqualTo("Xin chào, hôm nay mình làm bánh flan mềm mịn.");
        assertThat(prompts.get(4)).isEqualTo("Bước 1, đánh trứng thật đều tay.");
        assertThat((String) prompts.get(5)).startsWith("Bước 2, nấu");
        assertThat((String) prompts.get(6)).startsWith("Món Bánh flan đã hoàn thành");
        // The script asks 20 + 3 x 20 + 30 s; the two template parts add only the time their voice needs.
        List<Map<String, Object>> visuals = (List<Map<String, Object>>) tracks.get(0).get("clips");
        assertThat(videoSeconds(visuals)).isBetween(115.0, 122.0);
        assertThat((double) visuals.get(1).get("start")).isGreaterThan((double) visuals.get(0).get("length") - 0.01);
    }

    // UTCID01
    @Test
    void fit_shortNarration_shouldNotStretchVideo() {
        List<String> texts = List.of("Bánh flan.", "Tổng quan công thức.", "Món đã xong.");
        RecipeVideoServiceImpl.Timing timing = RecipeVideoServiceImpl.fit(texts, List.of(0.0, 0.0, 5.0));
        assertThat(timing.texts()).isEqualTo(texts);
        // Each part lasts what its voice needs (or what the script asks), there is no minimum video length.
        assertThat(timing.seconds()).containsExactly(1.52, 2.23, 5.0);
    }

    // UTCID02
    @Test
    void fit_longScriptSeconds_shouldStayUnderFourMinutes() {
        // The script asks 10 x 30 s: cut back under 4 minutes, never under the time the voice needs.
        List<String> texts = java.util.Collections.nCopies(10, "x".repeat(140));
        RecipeVideoServiceImpl.Timing timing = RecipeVideoServiceImpl.fit(texts, java.util.Collections.nCopies(10, 30.0));
        double total = timing.seconds().stream().mapToDouble(Double::doubleValue).sum();
        assertThat(total).isLessThanOrEqualTo(220.0).isGreaterThan(180.0);
        assertThat(timing.seconds()).allSatisfy(s -> assertThat(s).isGreaterThanOrEqualTo(140 / 14.0 + 0.8));
    }

    // UTCID03
    @Test
    void fit_overlongNarration_shouldShortenAtSentenceBreaks() {
        // Narration that alone would take over 4 minutes is shortened at sentence breaks.
        String sentence = "Cho bột vào âu và khuấy đều tay cho đến khi mịn. ";
        List<String> texts = java.util.Collections.nCopies(12, sentence.repeat(6).trim());
        RecipeVideoServiceImpl.Timing timing = RecipeVideoServiceImpl.fit(texts, java.util.Collections.nCopies(12, 0.0));
        assertThat(timing.seconds().stream().mapToDouble(Double::doubleValue).sum()).isBetween(120.0, 220.0);
        assertThat(timing.texts()).allSatisfy(t -> assertThat(t).endsWith(".").hasSizeLessThan(sentence.repeat(6).trim().length()));
    }

    // UTCID01
    @Test
    void limitSegments_tooMany_shouldTakeFromLongestStepsAndKeepOneEach() {
        assertThat(RecipeVideoServiceImpl.limitSegments(List.of(3, 1, 3, 2), 18)).containsExactly(3, 1, 3, 2);
        assertThat(RecipeVideoServiceImpl.limitSegments(List.of(3, 1, 3, 2), 6)).containsExactly(1, 1, 2, 2);
        assertThat(RecipeVideoServiceImpl.limitSegments(java.util.Collections.nCopies(25, 2), 18))
                .hasSize(25).containsOnly(1);
    }

    // ------------------------------------------------------------ background planning

    // UTCID17
    @Test
    void createVideo_shorthandInNarration_shouldBeSpokenInWords() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenReturn("r-17");
        createAndSend();
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        assertThat(edit.getValue().toString()).contains("Hấp ở 100 độ C.");
        // The slide keeps the short form.
        verify(slides).step(any(), any(), eq(2), eq(2), eq("Hấp ở 100°C"), anyList(), anyList(), anyList(), any(), any());
    }

    // UTCID18
    @Test
    void createVideo_queueFull_shouldFailRenderAndThrowServiceUnavailable() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        doThrow(new TaskRejectedException("full")).when(jobDispatcher).dispatch(any());
        assertCode(() -> service.createVideo(request(recipe.getId())), VideoRenderErrorCode.VIDEO_RENDER_BUSY);
        assertThat(renders.values()).extracting(RecipeVideoRender::getStatus).containsExactly("FAILED");
        assertThat(renders.values()).extracting(RecipeVideoRender::getErrorCode).containsExactly("RENDER_QUEUE_FULL");
    }

    // UTCID01
    @Test
    void planRender_cancelledWhileLlmWorks_shouldNotRequestClips() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(scriptWriter.write(any())).thenAnswer(inv -> {
            renders.values().forEach(r -> r.setStatus("FAILED"));
            return null;
        });
        assertThat(createAndPlan().getStatus()).isEqualTo("FAILED");
        verify(clipLibrary, never()).request(anyList(), any());
    }

    // UTCID02
    @Test
    void planRender_unexpectedError_shouldFailRenderAndNotify() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(scriptWriter.write(any())).thenThrow(new IllegalStateException("boom"));
        RecipeVideoRender render = createAndPlan();
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("boom");
        assertThat(render.getErrorCode()).isEqualTo("RENDER_FAILED");
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    // UTCID03
    @Test
    void planRender_voicesMade_shouldTimePartsAndClipsByTheirLength() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(narrator.speak(anyList(), any())).thenAnswer(inv -> inv.<List<String>>getArgument(0).stream()
                .map(text -> new VideoNarrator.Voice("https://cdn/voice.mp3", 7.5)).toList());
        when(shotstackService.createRender(any())).thenReturn("r-v");
        createAndSend();

        // Every part lasts its voice + 0.5 s; the step's 8 s at 0.8x need a 6 s clip.
        ArgumentCaptor<List<VideoClipLibrary.ClipNeed>> needs = ArgumentCaptor.forClass(List.class);
        verify(clipLibrary).request(needs.capture(), any());
        assertThat(needs.getValue()).extracting(VideoClipLibrary.ClipNeed::lengthSeconds).containsExactly(6);
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        List<Map<String, Object>> voices = (List<Map<String, Object>>) tracks.getLast().get("clips");
        assertThat(voices).extracting(v -> v.get("start")).startsWith(0.0, 8.0, 16.0);
        assertThat(voices).allSatisfy(v -> assertThat(v.get("asset"))
                .isEqualTo(Map.of("type", "audio", "src", "https://cdn/voice.mp3")));
        // The voices were made once, while planning.
        verify(narrator).speak(anyList(), any());
    }

    // UTCID04
    @Test
    void planRender_realVoicesTooLong_shouldShortenAndReadChangedLinesAgain() {
        fullRecipe();
        recipe.setDescription("Món bánh mềm mịn, thơm béo. ".repeat(12).trim());
        TestAuth.login(owner, "ROLE_CUSTOMER");
        // A very slow voice: 2 characters per second.
        when(narrator.speak(anyList(), any())).thenAnswer(inv -> inv.<List<String>>getArgument(0).stream()
                .map(text -> new VideoNarrator.Voice("https://cdn/voice.mp3", text.length() / 2.0)).toList());
        when(shotstackService.createRender(any())).thenReturn("r-v");
        RecipeVideoRender render = createAndSend();
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        verify(narrator, times(2)).speak(anyList(), any());
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        assertThat(videoSeconds((List<Map<String, Object>>) tracks.get(0).get("clips"))).isLessThanOrEqualTo(230.1);
    }

    // UTCID19
    @Test
    void createVideo_subtitlesEnabled_shouldShowOriginalTextOnTopTrack() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        ReflectionTestUtils.setField(service, "subtitlesEnabled", true);
        ReflectionTestUtils.setField(service, "subtitleFontUrl", "https://r2/fonts/f.ttf");
        when(shotstackService.createRender(any())).thenReturn("r-s");
        createAndSend();
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        assertThat(edit.getValue().toString()).contains("https://r2/fonts/f.ttf");
        assertThat(tracks.get(0).toString()).contains("rich-text").contains("100°C").doesNotContain("100 độ C");
        assertThat(tracks.getLast().toString()).contains("100 độ C");
    }

    // UTCID20
    @Test
    void createVideo_music_shouldPlayForTheWholeVideo() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        Map<String, Object> clip = Map.of("asset", Map.of("type", "audio", "src", "https://r2/music/1.mp3"));
        ArgumentCaptor<Double> seconds = ArgumentCaptor.forClass(Double.class);
        when(music.clips(eq(recipe.getId()), seconds.capture())).thenReturn(List.of(clip));
        when(shotstackService.createRender(any())).thenReturn("r-m");
        createAndSend();
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) ((Map<String, Object>) edit.getValue().get("timeline")).get("tracks");
        assertThat(tracks.getLast()).isEqualTo(Map.of("clips", List.of(clip)));
        double end = ((List<Map<String, Object>>) tracks.getFirst().get("clips")).stream()
                .mapToDouble(c -> (double) c.get("start") + (double) c.get("length")).max().orElseThrow();
        assertThat(seconds.getValue()).isCloseTo(end, org.assertj.core.data.Offset.offset(0.05));
    }

    private static List<String> shotNames(List<RecipeVideoServiceImpl.Shot> shots) {
        return shots.stream().map(s -> (s.clip() == null ? "slide" : s.clip().url()) + " " + s.seconds()).toList();
    }

    // UTCID01
    @Test
    void shots_clipTooShort_shouldSlowDownThenNextAngleThenPlayAgain() {
        VideoClipLibrary.ReadyClip a = new VideoClipLibrary.ReadyClip("a", 7);
        VideoClipLibrary.ReadyClip b = new VideoClipLibrary.ReadyClip("b", 7);
        // 7 s at 0.8x = 8.75 s, at 0.7x = 10 s.
        assertThat(shotNames(RecipeVideoServiceImpl.shots(List.of(a, b), 0, 8, 0.8, 0.7))).containsExactly("a 8.0");
        assertThat(shotNames(RecipeVideoServiceImpl.shots(List.of(a, b), 0, 10, 0.8, 0.7))).containsExactly("a 10.0");
        assertThat(shotNames(RecipeVideoServiceImpl.shots(List.of(a, b), 0, 15, 0.8, 0.7))).containsExactly("a 10.0", "b 5.0");
        assertThat(shotNames(RecipeVideoServiceImpl.shots(List.of(a, b), 0, 25, 0.8, 0.7)))
                .containsExactly("a 10.0", "b 10.0", "a 5.0");
        assertThat(shotNames(RecipeVideoServiceImpl.shots(List.of(), 3, 4, 0.8, 0.7))).containsExactly("slide 4.0");
    }

    // UTCID02
    @Test
    void shots_littleTimeLeft_shouldNotFlashByOrRestart() {
        VideoClipLibrary.ReadyClip a = new VideoClipLibrary.ReadyClip("a", 7);
        assertThat(shotNames(RecipeVideoServiceImpl.shots(List.of(a), 0, 11, 0.8, 0.7))).containsExactly("a 9.0", "a 2.0");
        // Under half a second: the clip is slowed a little more instead.
        List<RecipeVideoServiceImpl.Shot> stretched = RecipeVideoServiceImpl.shots(List.of(a), 0, 10.4, 0.8, 0.7);
        assertThat(shotNames(stretched)).containsExactly("a 10.4");
        assertThat(stretched.getFirst().speed()).isEqualTo(0.673);
    }

    // UTCID05
    @Test
    void planRender_clipsAndVoices_shouldBeCountedForTheRequestedVideo() {
        fullRecipe();
        clipDesign();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        RecipeVideoRender render = createAndPlan();
        VideoCosts.Payer payer = new VideoCosts.Payer(render.getId(), recipe.getId(), "Bánh flan", owner);
        verify(narrator).speak(anyList(), eq(payer));
        verify(clipLibrary).request(anyList(), eq(payer));
    }

    // UTCID11
    @Test
    void handleRenderResult_cancelledRenderDone_shouldStillCountItsCost() {
        RecipeVideoRender render = renderFor("FAILED", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://x/v.mp4", null, 90.0));
        verify(costs).recordRender(render, 90.0);
        assertThat(render.getStatus()).isEqualTo("FAILED");
        verify(shotstackService, never()).downloadOutput(any());
    }

    // UTCID01
    @Test
    void failStalledPlanning_planningLost_shouldFailRenderAndNotify() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        service.createVideo(request(recipe.getId()));
        when(renderRepository.findAllByStatusAndCreatedAtBefore(eq("PLANNING"), any()))
                .thenReturn(List.copyOf(renders.values()));
        service.failStalledPlanning();
        assertThat(renders.values()).extracting(RecipeVideoRender::getStatus).containsExactly("FAILED");
        assertThat(renders.values()).extracting(RecipeVideoRender::getErrorCode).containsExactly("RENDER_INTERRUPTED");
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    // ------------------------------------------------------------ PROCESSING time limit

    private RecipeVideoRender stalledProcessing() {
        fullRecipe();
        RecipeVideoRender render = RecipeVideoRender.builder().id(UUID.randomUUID()).recipeId(recipe.getId())
                .userId(owner).renderId("r-stalled").status("PROCESSING")
                .createdAt(Instant.now().minus(Duration.ofMinutes(90)))
                .processingStartedAt(Instant.now().minus(Duration.ofMinutes(31))).build();
        renders.put(render.getId(), render);
        return render;
    }

    // UTCID01
    @Test
    void continueRender_sentToShotstack_shouldRecordWhenProcessingStarted() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        Instant before = Instant.now();
        RecipeVideoRender render = createAndSend();
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        assertThat(render.getProcessingStartedAt()).isNotNull().isAfterOrEqualTo(before);
    }

    // UTCID02
    @Test
    void failStalledProcessing_pastTimeLimit_shouldFailWithCodeAndNotify() {
        RecipeVideoRender render = stalledProcessing();
        ArgumentCaptor<Instant> limit = ArgumentCaptor.forClass(Instant.class);
        when(renderRepository.findAllByStatusAndProcessingStartedAtBefore(eq("PROCESSING"), limit.capture()))
                .thenReturn(List.of(render));
        Instant now = Instant.now();
        service.failStalledProcessing();
        // Counted from when processing started, 30 minutes by default, not from createdAt.
        assertThat(Duration.between(limit.getValue(), now).toMinutes()).isBetween(29L, 30L);
        verify(renderRepository).startUntimedProcessing(any());
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorCode()).isEqualTo("RENDER_FAILED");
        assertThat(render.getErrorMessage()).contains("r-stalled").contains("30 minutes");
        assertThat(render.getCompletedAt()).isNotNull();
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), any(), any());
    }

    // UTCID03
    @Test
    void failStalledProcessing_finishedMeanwhile_shouldNotNotify() {
        RecipeVideoRender render = stalledProcessing();
        when(renderRepository.findAllByStatusAndProcessingStartedAtBefore(eq("PROCESSING"), any()))
                .thenReturn(List.of(render));
        render.setStatus("DONE");
        service.failStalledProcessing();
        assertThat(render.getStatus()).isEqualTo("DONE");
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    // UTCID04
    @Test
    void failStalledProcessing_nothingStalled_shouldDoNothing() {
        RecipeVideoRender render = stalledProcessing();
        when(renderRepository.findAllByStatusAndProcessingStartedAtBefore(eq("PROCESSING"), any())).thenReturn(List.of());
        service.failStalledProcessing();
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        verify(renderRepository, never()).failProcessing(any(), any(), any(), any());
    }

    // UTCID05
    @Test
    void planRender_noCredits_shouldFailWithCreditExhausted() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(scriptWriter.write(any())).thenThrow(com.manhnv.capstonebakerai.videorender.service.VideoStoppedException
                .noCredits(null, new com.manhnv.capstonebakerai.videorender.client.InsufficientCreditsException("{}", null)));
        RecipeVideoRender render = createAndPlan();
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorCode()).isEqualTo("RENDER_CREDIT_EXHAUSTED");
    }

    // UTCID06
    @Test
    void getLatestRender_failedBeforeErrorCodeExisted_shouldStillHaveCode() {
        UUID recipeId = UUID.randomUUID();
        when(renderRepository.findFirstByRecipeIdOrderByCreatedAtDesc(recipeId)).thenReturn(Optional.of(
                RecipeVideoRender.builder().recipeId(recipeId).renderId("r").status("FAILED")
                        .errorMessage("Cancelled by user").build()));
        assertThat(service.getLatestRender(recipeId).getErrorCode()).isEqualTo("CANCELLED_BY_USER");
    }

    // ------------------------------------------------------------ step narration

    private static RecipeVideoServiceImpl.StepSnapshot step(String instruction, String notes) {
        return new RecipeVideoServiceImpl.StepSnapshot(RecipeStepType.COOKING, 10, instruction, notes, List.of("Trứng 2 quả"), List.of("Bát"));
    }

    // UTCID01
    @Test
    void stepNarration_stepWithNote_shouldBuildSpokenText() {
        String narration = RecipeVideoServiceImpl.stepNarration(step("Đánh tan trứng với đường", "Không đánh quá lâu"), 2);
        assertThat(narration).isEqualTo("Bước 2, nấu, khoảng 10 phút. Đánh tan trứng với đường. Lưu ý: Không đánh quá lâu.");
        assertThat(narration).doesNotContain("Trứng 2 quả").doesNotContain("Bát");
    }

    // UTCID02
    @Test
    void stepNarration_longInstruction_shouldCapLengthAndDropNote() {
        String instruction = "Cho bột vào âu, đổ sữa từ từ và khuấy đều tay cho đến khi hỗn hợp mịn. ".repeat(5).trim();
        String narration = RecipeVideoServiceImpl.stepNarration(step(instruction, "Ghi chú rất dài ".repeat(10)), 1);
        assertThat(narration.length()).isLessThanOrEqualTo(200);
        assertThat(narration).endsWith(".").doesNotContain("Lưu ý");
    }

    // UTCID01
    @Test
    void splitNarration_twoSegments_shouldSplitAtSentenceBreak() {
        String text = "Bước 1, nấu, khoảng 10 phút. Cho bột vào âu, đổ sữa từ từ và khuấy đều. "
                + "Khuấy tới khi hỗn hợp mịn, không còn vón cục. Để nghỉ mười phút.";
        List<String> parts = RecipeVideoServiceImpl.splitNarration(text, 2);
        assertThat(parts).hasSize(2);
        assertThat(String.join(" ", parts)).isEqualTo(text);
        assertThat(parts.get(0)).endsWith(".");
    }

    // UTCID02
    @Test
    void splitNarration_onePart_shouldKeepText() {
        assertThat(RecipeVideoServiceImpl.splitNarration("Ngắn gọn.", 1)).containsExactly("Ngắn gọn.");
    }
}
