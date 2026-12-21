package com.manhnv.capstonebakerai.videorender.scheduler;

import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.service.RecipeVideoService;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecipeVideoRenderPollerUnitTest {

    private final RecipeVideoRenderRepository renderRepository = mock(RecipeVideoRenderRepository.class);
    private final ShotstackService shotstackService = mock(ShotstackService.class);
    private final VideoClipLibrary clipLibrary = mock(VideoClipLibrary.class);
    private final RecipeVideoService recipeVideoService = mock(RecipeVideoService.class);
    private final RecipeVideoRenderPoller poller =
            new RecipeVideoRenderPoller(renderRepository, shotstackService, clipLibrary, recipeVideoService);

    private static RecipeVideoRender render(String renderId) {
        return RecipeVideoRender.builder().renderId(renderId).status("PROCESSING").build();
    }

    // UTCID01
    @Test
    void pollRecipeVideoRenders_twoProcessingRenders_shouldPollBoth() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1"), render("r-2")));
        poller.run();
        verify(shotstackService).pollAndPublish("r-1");
        verify(shotstackService).pollAndPublish("r-2");
    }

    // UTCID02
    @Test
    void pollRecipeVideoRenders_oneProcessingRender_shouldPollIt() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1")));
        poller.run();
        verify(shotstackService).pollAndPublish("r-1");
    }

    // UTCID03
    @Test
    void pollRecipeVideoRenders_noProcessingRender_shouldNotCallShotstack() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of());
        poller.run();
        verifyNoInteractions(shotstackService);
    }

    // UTCID04
    @Test
    void pollRecipeVideoRenders_onePollFails_shouldContinueWithOthers() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1"), render("r-2")));
        doThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook"))
                .when(shotstackService).pollAndPublish("r-1");
        assertThatCode(poller::run).doesNotThrowAnyException();
        verify(shotstackService).pollAndPublish("r-1");
        verify(shotstackService).pollAndPublish("r-2");
    }

    // UTCID05
    @Test
    void pollRecipeVideoRenders_renderWaitingForClips_shouldRefreshClipsThenContinue() {
        UUID waiting = UUID.randomUUID();
        when(renderRepository.findAllByStatus("GENERATING_CLIPS")).thenReturn(List.of(
                RecipeVideoRender.builder().id(waiting).status("GENERATING_CLIPS").build()));
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of());
        poller.run();
        var order = inOrder(clipLibrary, recipeVideoService);
        order.verify(clipLibrary).refreshPending();
        order.verify(recipeVideoService).continueRender(waiting);
    }

    // UTCID06
    @Test
    void pollRecipeVideoRenders_clipOrContinueFails_shouldKeepGoing() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        doThrow(new IllegalStateException("clips down")).when(clipLibrary).refreshPending();
        when(renderRepository.findAllByStatus("GENERATING_CLIPS")).thenReturn(List.of(
                RecipeVideoRender.builder().id(first).build(), RecipeVideoRender.builder().id(second).build()));
        doThrow(new IllegalStateException("boom")).when(recipeVideoService).continueRender(first);
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1")));
        assertThatCode(poller::run).doesNotThrowAnyException();
        verify(recipeVideoService).continueRender(second);
        verify(shotstackService).pollAndPublish("r-1");
    }

    // UTCID07
    @Test
    void pollRecipeVideoRenders_shouldFailStalledProcessingBeforePollingShotstack() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1")));
        poller.run();
        var order = inOrder(recipeVideoService, shotstackService);
        order.verify(recipeVideoService).failStalledProcessing();
        order.verify(shotstackService).pollAndPublish("r-1");
    }

    // UTCID08
    @Test
    void pollRecipeVideoRenders_stalledCheckFails_shouldStillPollShotstack() {
        doThrow(new IllegalStateException("db down")).when(recipeVideoService).failStalledProcessing();
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1")));
        assertThatCode(poller::run).doesNotThrowAnyException();
        verify(shotstackService).pollAndPublish("r-1");
    }
}
