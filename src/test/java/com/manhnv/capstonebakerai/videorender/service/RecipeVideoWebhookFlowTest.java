package com.manhnv.capstonebakerai.videorender.service;

import com.manhnv.capstonebakerai.videorender.dto.request.ShotstackWebhookRequest;
import com.manhnv.capstonebakerai.media.entity.Media;
import com.manhnv.capstonebakerai.media.enums.R2BucketType;
import com.manhnv.capstonebakerai.media.repository.MediaRepository;
import com.manhnv.capstonebakerai.media.service.R2StorageService;
import com.manhnv.capstonebakerai.videorender.client.ShotstackServiceImpl;
import com.manhnv.capstonebakerai.recipe.entity.Recipe;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.recipe.helper.RecipeMediaHelper;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.service.impl.RecipeVideoServiceImpl;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;
import com.manhnv.capstonebakerai.videorender.composer.VideoPhotoEmbedder;
import com.manhnv.capstonebakerai.videorender.composer.VideoSlides;
import com.manhnv.capstonebakerai.videorender.composer.VideoThemeSelector;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RecipeVideoWebhookFlowTest {
    private static final String VERIFIED_URL = "https://verified.test/video.mp4";
    private static final String STORED_URL = "https://cdn.test/media/videos/video.mp4";

    @Test
    void handleWebhook_verifiedCompletion_shouldStoreAndAttachBeforeReturning() {
        runWebhook("done", null, true);
    }

    @Test
    void handleWebhook_forgedSuccessButProviderFailed_shouldUseProviderFailure() {
        runWebhook("failed", "Render failed", false);
    }

    @Test
    void handleWebhook_hostingCopyCallback_shouldAcknowledgeWithoutVerification() {
        var builder = RestClient.builder().baseUrl("https://shotstack.test");
        var server = MockRestServiceServer.bindTo(builder).build();
        var publisher = mock(org.springframework.context.ApplicationEventPublisher.class);
        var shotstack = new ShotstackServiceImpl(builder.build(), publisher);
        var callback = new ShotstackWebhookRequest();
        callback.setType("serve");
        callback.setAction("copy");
        callback.setId("894ffa44-f4dd-4efa-8eae-9a067046ed9c");

        assertDoesNotThrow(() -> shotstack.handleWebhook(callback));
        server.verify();
        verifyNoInteractions(publisher);
    }

    private void runWebhook(String status, String error, boolean completed) {
        var builder = RestClient.builder().baseUrl("https://shotstack.test");
        var server = MockRestServiceServer.bindTo(builder).build();
        var renders = mock(RecipeVideoRenderRepository.class);
        var recipes = mock(RecipeRepository.class);
        var mediaRepository = mock(MediaRepository.class);
        var storage = mock(R2StorageService.class);
        var mediaHelper = mock(RecipeMediaHelper.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        var notifications = mock(com.manhnv.capstonebakerai.notification.service.NotificationService.class);
        var userId = UUID.randomUUID();
        var recipeId = UUID.randomUUID();
        var render = RecipeVideoRender.builder().recipeId(recipeId).userId(userId)
                .renderId("render-1").status("PROCESSING").build();
        when(renders.findByRenderId("render-1")).thenReturn(Optional.of(render));
        when(renders.findById(any())).thenReturn(Optional.of(render));
        var recipe = new Recipe();
        byte[] videoBytes = {1, 2, 3};
        if (completed) {
            when(recipes.findById(recipeId)).thenReturn(Optional.of(recipe));
            when(mediaRepository.save(any(Media.class))).thenAnswer(call -> call.getArgument(0));
            when(storage.publicUrl(anyString())).thenReturn(STORED_URL);
        }
        String body = "{\"response\":{\"status\":\"" + status + "\""
                + (completed ? ",\"url\":\"" + VERIFIED_URL + "\"" : ",\"error\":\"" + error + "\"") + "}}";
        server.expect(requestTo("https://shotstack.test/render/render-1"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        try (var context = new AnnotationConfigApplicationContext()) {
            var shotstack = spy(new ShotstackServiceImpl(builder.build(), context));
            doReturn(videoBytes).when(shotstack).downloadOutput(VERIFIED_URL);
            var service = new RecipeVideoServiceImpl(shotstack, renders, recipes, mediaRepository,
                    storage, mediaHelper, transactionManager, mock(VideoThemeSelector.class), mock(VideoSlides.class),
                    mock(VideoPhotoEmbedder.class), notifications, mock(VideoClipLibrary.class),
                    new com.manhnv.capstonebakerai.videorender.config.VideoClipProperties(),
                    tools.jackson.databind.json.JsonMapper.builder().build(),
                    mock(com.manhnv.capstonebakerai.videorender.composer.VideoScriptWriter.class),
                    mock(VideoRenderJobDispatcher.class), mock(VideoNarrator.class), mock(VideoCosts.class), mock(VideoMusic.class));
            context.registerBean(RecipeVideoService.class, () -> service);
            context.refresh();
            var callback = new ShotstackWebhookRequest();
            callback.setId("render-1");
            callback.setType("edit");
            callback.setAction("render");
            callback.setStatus("done");
            callback.setUrl("https://untrusted.test/video.mp4");
            shotstack.handleWebhook(callback);
            assertEquals(completed ? "DONE" : "FAILED", render.getStatus());
            assertNotNull(render.getCompletedAt());
            verify(notifications).create(eq(userId), eq(completed ? "Video AI đã sẵn sàng" : "Tạo video AI thất bại"),
                    anyString(), eq(com.manhnv.capstonebakerai.notification.enums.NotificationRefType.RECIPE_VIDEO), eq(recipeId));
            verify(renders).save(render);
            verify(shotstack, never()).downloadOutput("https://untrusted.test/video.mp4");
            if (completed) {
                verify(storage).upload(eq(R2BucketType.PUBLIC), anyString(), eq(videoBytes), eq("video/mp4"));
                assertEquals(STORED_URL, recipe.getMedia().getUrl());
                assertEquals(STORED_URL, render.getVideoUrl());
                verify(recipes).save(recipe);
            } else {
                assertEquals(error, render.getErrorMessage());
                verifyNoInteractions(mediaRepository, storage);
            }
        }
        server.verify();
    }
}
