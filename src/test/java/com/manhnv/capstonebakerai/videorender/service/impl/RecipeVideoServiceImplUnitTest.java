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
import com.manhnv.capstonebakerai.videorender.composer.VideoSlides;
import com.manhnv.capstonebakerai.videorender.composer.VideoTheme;
import com.manhnv.capstonebakerai.videorender.composer.VideoThemeSelector;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.user.entity.User;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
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

    private RecipeVideoServiceImpl service;
    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private Recipe recipe;

    @BeforeEach
    void setUp() {
        service = new RecipeVideoServiceImpl(shotstackService, renderRepository, recipeRepository, mediaRepository, storageService,
                new RecipeMediaHelper(mediaRepository, mock(RecipeStepImageRepository.class), cleanupService),
                mock(PlatformTransactionManager.class), themeSelector, slides, photoEmbedder, notificationService);
        ReflectionTestUtils.setField(service, "ttsModel", "elevenlabs-turbo-v2.5");
        ReflectionTestUtils.setField(service, "ttsVoice", "Sarah");
        ReflectionTestUtils.setField(service, "ttsLanguage", "vi");
        when(themeSelector.select(any(), any(), any(), any(), anyList())).thenReturn(new VideoDesign(
                new VideoTheme("p", "d", "#fff", "#fee", "#f00", "#fc0", "#000"), List.of("bowl", "oven")));
        when(slides.intro(any(), any(), any(), any(), anyList(), anyDouble())).thenReturn(Map.of("type", "html"));
        when(renderRepository.save(any())).thenAnswer(inv -> {
            RecipeVideoRender render = inv.getArgument(0);
            if (render.getId() == null) render.setId(UUID.randomUUID());
            return render;
        });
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

    private static void assertStatus(ThrowingCallable call, HttpStatus status, String reason) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class).satisfies(e -> {
            assertThat(((ResponseStatusException) e).getStatusCode().value()).isEqualTo(status.value());
            assertThat(((ResponseStatusException) e).getReason()).isEqualTo(reason);
        });
    }

    @Test
    void CreateRecipeVideo_UTCID01() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenReturn("r-1");
        RecipeVideoRenderResponse response = service.createVideo(request(recipe.getId()));
        assertThat(response.getRenderId()).isEqualTo("r-1");
        assertThat(response.getStatus()).isEqualTo("PROCESSING");
        ArgumentCaptor<RecipeVideoRender> saved = ArgumentCaptor.forClass(RecipeVideoRender.class);
        verify(renderRepository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(owner);
        assertThat(saved.getValue().getRecipeId()).isEqualTo(recipe.getId());
        verify(slides).intro(any(), any(), any(), any(), anyList(), anyDouble());
        verify(slides).overview(any(), any(), any(), any(), any(), anyInt());
        verify(slides, times(2)).list(any(), any(), any(), any(), anyList(), any());
        verify(slides, times(2)).step(any(), any(), anyInt(), anyInt(), any(), anyList(), anyList(), anyList(), any(), any(), anyList(), anyDouble());
        verify(slides).outro(any(), any());
    }

    @Test
    void CreateRecipeVideo_UTCID02() {
        fullRecipe();
        TestAuth.login(other, "ROLE_ADMIN");
        when(shotstackService.createRender(any())).thenReturn("r-2");
        RecipeVideoRenderResponse response = service.createVideo(request(recipe.getId()));
        assertThat(response.getStatus()).isEqualTo("PROCESSING");
        ArgumentCaptor<RecipeVideoRender> saved = ArgumentCaptor.forClass(RecipeVideoRender.class);
        verify(renderRepository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(other);
        verify(slides, times(2)).list(any(), any(), any(), any(), anyList(), any());
    }

    @Test
    void CreateRecipeVideo_UTCID03() {
        emptyRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenReturn("r-3");
        assertThat(service.createVideo(request(recipe.getId())).getStatus()).isEqualTo("PROCESSING");
        ArgumentCaptor<Map<String, Object>> edit = ArgumentCaptor.forClass(Map.class);
        verify(shotstackService).createRender(edit.capture());
        Map<String, Object> timeline = (Map<String, Object>) edit.getValue().get("timeline");
        List<Map<String, Object>> tracks = (List<Map<String, Object>>) timeline.get("tracks");
        assertThat((List<?>) tracks.get(0).get("clips")).hasSize(3);
        verify(slides, never()).list(any(), any(), any(), any(), anyList(), any());
        verify(slides, never()).step(any(), any(), anyInt(), anyInt(), any(), anyList(), anyList(), anyList(), any(), any(), anyList(), anyDouble());
    }

    @Test
    void CreateRecipeVideo_UTCID04() {
        TestAuth.login(owner, "ROLE_CUSTOMER");
        assertStatus(() -> service.createVideo(request(UUID.randomUUID())), HttpStatus.NOT_FOUND, "Recipe not found");
        verify(renderRepository, never()).save(any());
    }

    @Test
    void CreateRecipeVideo_UTCID05() {
        fullRecipe();
        TestAuth.login(other, "ROLE_STAFF");
        assertStatus(() -> service.createVideo(request(recipe.getId())), HttpStatus.FORBIDDEN, "Only the recipe owner can create its video");
        verify(renderRepository, never()).save(any());
    }

    @Test
    void CreateRecipeVideo_UTCID06() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(renderRepository.existsByRecipeIdAndStatus(recipe.getId(), "PROCESSING")).thenReturn(true);
        assertStatus(() -> service.createVideo(request(recipe.getId())), HttpStatus.CONFLICT,
                "A video is already being rendered for this recipe");
        verify(shotstackService, never()).createRender(any());
        verify(renderRepository, never()).save(any());
    }

    @Test
    void CreateRecipeVideo_UTCID07() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured"));
        assertStatus(() -> service.createVideo(request(recipe.getId())), HttpStatus.SERVICE_UNAVAILABLE, "Shotstack API key is not configured");
        verify(renderRepository, never()).save(any());
    }

    @Test
    void CreateRecipeVideo_UTCID08() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack render request failed"));
        assertStatus(() -> service.createVideo(request(recipe.getId())), HttpStatus.BAD_GATEWAY, "Shotstack render request failed");
        verify(renderRepository, never()).save(any());
    }

    @Test
    void CreateRecipeVideo_UTCID09() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        when(shotstackService.createRender(any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Shotstack did not return a render ID"));
        assertStatus(() -> service.createVideo(request(recipe.getId())), HttpStatus.BAD_GATEWAY, "Shotstack did not return a render ID");
        verify(renderRepository, never()).save(any());
    }

    private RecipeVideoRender processing(UUID recipeId) {
        RecipeVideoRender render = RecipeVideoRender.builder().id(UUID.randomUUID()).recipeId(recipeId).userId(owner)
                .renderId("r-1").status("PROCESSING").build();
        when(renderRepository.findByRecipeIdAndStatus(recipeId, "PROCESSING")).thenReturn(Optional.of(render));
        return render;
    }

    @Test
    void CancelRecipeVideoRender_UTCID01() {
        fullRecipe();
        RecipeVideoRender render = processing(recipe.getId());
        TestAuth.login(owner, "ROLE_CUSTOMER");
        RecipeVideoRenderResponse response = service.cancelProcessingRender(recipe.getId());
        assertThat(response.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Cancelled by user");
        assertThat(render.getCompletedAt()).isNotNull();
    }

    @Test
    void CancelRecipeVideoRender_UTCID02() {
        fullRecipe();
        RecipeVideoRender render = processing(recipe.getId());
        TestAuth.login(other, "ROLE_ADMIN");
        assertThat(service.cancelProcessingRender(recipe.getId()).getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).isEqualTo("Cancelled by user");
    }

    @Test
    void CancelRecipeVideoRender_UTCID03() {
        TestAuth.login(owner, "ROLE_CUSTOMER");
        assertStatus(() -> service.cancelProcessingRender(UUID.randomUUID()), HttpStatus.NOT_FOUND, "Recipe not found");
        verify(renderRepository, never()).save(any());
    }

    @Test
    void CancelRecipeVideoRender_UTCID04() {
        fullRecipe();
        RecipeVideoRender render = processing(recipe.getId());
        TestAuth.login(other, "ROLE_CUSTOMER");
        assertStatus(() -> service.cancelProcessingRender(recipe.getId()), HttpStatus.FORBIDDEN, "Only the recipe owner can create its video");
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
    }

    @Test
    void CancelRecipeVideoRender_UTCID05() {
        fullRecipe();
        TestAuth.login(owner, "ROLE_CUSTOMER");
        assertStatus(() -> service.cancelProcessingRender(recipe.getId()), HttpStatus.NOT_FOUND, "No render in progress for this recipe");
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

    @Test
    void HandleRecipeVideoRenderResult_UTCID01() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertAttached(render);
        assertThat(oldVideo.getStatus()).isEqualTo(MediaStatus.DELETING);
        TestAuth.commitTx();
        verify(cleanupService).deleteIfTempOrDeleting(oldVideo.getId());
        verify(notificationService).create(eq(owner), eq("Video AI đã sẵn sàng"), anyString(), eq(NotificationRefType.RECIPE_VIDEO), eq(recipe.getId()));
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID02() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "DONE", "https://shotstack/out.mp4", null));
        assertAttached(render);
        assertThat(oldVideo.getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(notificationService).create(eq(owner), eq("Video AI đã sẵn sàng"), anyString(), any(), any());
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID03() {
        RecipeVideoRender render = renderFor("DONE", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertThat(recipe.getMedia()).isSameAs(oldVideo);
        verify(shotstackService, never()).downloadOutput(any());
        verify(renderRepository, never()).save(any());
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
        assertThat(render.getStatus()).isEqualTo("DONE");
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID04() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "failed", null, "x".repeat(3000)));
        assertThat(render.getStatus()).isEqualTo("FAILED");
        assertThat(render.getErrorMessage()).hasSize(2000);
        assertThat(render.getCompletedAt()).isNotNull();
        verify(notificationService).create(eq(owner), eq("Tạo video AI thất bại"), anyString(), eq(NotificationRefType.RECIPE_VIDEO), eq(recipe.getId()));
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID05() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "rendering", null, null));
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        verify(shotstackService, never()).downloadOutput(any());
        verify(renderRepository, never()).save(any());
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID06() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, false);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertAttached(render);
        verify(cleanupService, never()).deleteIfTempOrDeleting(any());
        verify(notificationService).create(eq(owner), eq("Video AI đã sẵn sàng"), anyString(), any(), any());
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID07() {
        RecipeVideoRender render = renderFor("PROCESSING", null, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null));
        assertAttached(render);
        assertThat(oldVideo.getStatus()).isEqualTo(MediaStatus.DELETING);
        verify(notificationService, never()).create(any(), any(), any(), any(), any());
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID08() {
        assertStatus(() -> service.handleRenderResult(new ShotstackRenderVerifiedEvent("missing", "done", "https://x", null)),
                HttpStatus.NOT_FOUND, "Render not found");
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID09() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        when(recipeRepository.findById(recipe.getId())).thenReturn(Optional.empty());
        assertStatus(() -> service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", "https://shotstack/out.mp4", null)),
                HttpStatus.NOT_FOUND, "Recipe not found");
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storageService).upload(eq(R2BucketType.PUBLIC), key.capture(), any(), eq("video/mp4"));
        verify(storageService).delete(R2BucketType.PUBLIC, key.getValue());
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
    }

    @Test
    void HandleRecipeVideoRenderResult_UTCID10() {
        RecipeVideoRender render = renderFor("PROCESSING", owner, true);
        service.handleRenderResult(new ShotstackRenderVerifiedEvent("r-1", "done", null, null));
        assertThat(render.getStatus()).isEqualTo("PROCESSING");
        verify(shotstackService, never()).downloadOutput(any());
        verify(renderRepository, never()).save(any());
        assertThat(new ArrayList<>(List.of(recipe.getMedia()))).containsExactly(oldVideo);
    }
}
