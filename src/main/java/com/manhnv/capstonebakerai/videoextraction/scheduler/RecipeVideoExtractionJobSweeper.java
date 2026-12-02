package com.manhnv.capstonebakerai.videoextraction.scheduler;

import com.manhnv.capstonebakerai.videoextraction.service.RecipeVideoExtractionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RecipeVideoExtractionJobSweeper {

    private final RecipeVideoExtractionService extractionService;

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void run() {
        try {
            extractionService.failStaleJobs();
        } catch (RuntimeException exception) {
            log.warn("Could not sweep stale recipe video extraction jobs: {}", exception.getMessage());
        }
    }
}
