package com.manhnv.capstonebakerai.videorender.scheduler;

import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecipeVideoRenderPollerUnitTest {

    private final RecipeVideoRenderRepository renderRepository = mock(RecipeVideoRenderRepository.class);
    private final ShotstackService shotstackService = mock(ShotstackService.class);
    private final RecipeVideoRenderPoller poller = new RecipeVideoRenderPoller(renderRepository, shotstackService);

    private static RecipeVideoRender render(String renderId) {
        return RecipeVideoRender.builder().renderId(renderId).status("PROCESSING").build();
    }

    @Test
    void PollRecipeVideoRenders_UTCID01() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1"), render("r-2")));
        poller.run();
        verify(shotstackService).pollAndPublish("r-1");
        verify(shotstackService).pollAndPublish("r-2");
    }

    @Test
    void PollRecipeVideoRenders_UTCID02() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1")));
        poller.run();
        verify(shotstackService).pollAndPublish("r-1");
    }

    @Test
    void PollRecipeVideoRenders_UTCID03() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of());
        poller.run();
        verifyNoInteractions(shotstackService);
    }

    @Test
    void PollRecipeVideoRenders_UTCID04() {
        when(renderRepository.findAllByStatus("PROCESSING")).thenReturn(List.of(render("r-1"), render("r-2")));
        doThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify Shotstack webhook"))
                .when(shotstackService).pollAndPublish("r-1");
        assertThatCode(poller::run).doesNotThrowAnyException();
        verify(shotstackService).pollAndPublish("r-1");
        verify(shotstackService).pollAndPublish("r-2");
    }
}
