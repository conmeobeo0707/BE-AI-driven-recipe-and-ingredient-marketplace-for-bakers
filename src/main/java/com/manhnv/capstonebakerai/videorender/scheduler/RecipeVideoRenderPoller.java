package com.manhnv.capstonebakerai.videorender.scheduler;

import com.manhnv.capstonebakerai.videorender.client.ShotstackService;
import com.manhnv.capstonebakerai.videorender.entity.RecipeVideoRender;
import com.manhnv.capstonebakerai.videorender.repository.RecipeVideoRenderRepository;
import com.manhnv.capstonebakerai.videorender.service.RecipeVideoService;
import com.manhnv.capstonebakerai.videorender.service.VideoClipLibrary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Drives recipe videos in the background, every 20 seconds:
 * <ol>
 *   <li>checks the AI action clips still being generated and stores finished ones in the library;</li>
 *   <li>fails renders whose background planning was lost (server restart);</li>
 *   <li>fails PROCESSING renders past {@code app.shotstack.processing-timeout-minutes} since they were sent;</li>
 *   <li>sends GENERATING_CLIPS renders whose clips are ready to Shotstack;</li>
 *   <li>re-checks PROCESSING renders with Shotstack — a fallback for its callback
 *   ({@code app.shotstack.callback-url}), which may never arrive (e.g. a dev-only ngrok tunnel that isn't
 *   running): without this a render would stay PROCESSING forever, blocking new attempts (409).</li>
 * </ol>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RecipeVideoRenderPoller {
    private static final String PROCESSING = "PROCESSING";
    private static final String GENERATING_CLIPS = "GENERATING_CLIPS";

    private final RecipeVideoRenderRepository renderRepository;
    private final ShotstackService shotstackService;
    private final VideoClipLibrary clipLibrary;
    private final RecipeVideoService recipeVideoService;

    @Scheduled(fixedDelay = 20_000, initialDelay = 20_000)
    public void run() {
        try {
            clipLibrary.refreshPending();
        } catch (Exception e) {
            log.warn("Could not refresh AI video clips", e);
        }
        try {
            recipeVideoService.failStalledPlanning();
        } catch (Exception e) {
            log.warn("Could not check stalled video planning", e);
        }
        for (RecipeVideoRender render : renderRepository.findAllByStatus(GENERATING_CLIPS)) {
            try {
                recipeVideoService.continueRender(render.getId());
            } catch (Exception e) {
                log.warn("Recipe video render {} could not continue yet", render.getId(), e);
            }
        }
        try {
            recipeVideoService.failStalledProcessing();
        } catch (Exception e) {
            log.warn("Could not check stalled video renders", e);
        }
        List<RecipeVideoRender> processing = renderRepository.findAllByStatus(PROCESSING);
        for (RecipeVideoRender render : processing) {
            try {
                shotstackService.pollAndPublish(render.getRenderId());
            } catch (Exception e) {
                // Still PROCESSING on Shotstack's side, or a transient call failure — just retry
                // on the next tick instead of letting one render's error block the others.
                log.debug("Recipe video render {} chưa xong hoặc chưa kiểm tra được: {}", render.getRenderId(), e.getMessage());
            }
        }
    }
}
