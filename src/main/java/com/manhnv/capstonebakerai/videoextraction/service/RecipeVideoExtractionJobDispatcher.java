package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.config.RecipeVideoExtractionProperties;
import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class RecipeVideoExtractionJobDispatcher {

    private final ThreadPoolTaskExecutor executor;

    public RecipeVideoExtractionJobDispatcher(RecipeVideoExtractionProperties properties) {
        int concurrency = Math.max(1, properties.getJobConcurrency());
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        executor.setQueueCapacity(Math.max(0, properties.getJobQueueCapacity()));
        executor.setThreadNamePrefix("recipe-video-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.initialize();
    }

    public void dispatch(Runnable task) {
        executor.execute(task);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
