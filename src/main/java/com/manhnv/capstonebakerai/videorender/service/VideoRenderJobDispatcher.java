package com.manhnv.capstonebakerai.videorender.service;

import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Plans requested videos in the background (two LLM calls, then the AI clip requests), so the API answers at
 * once. The queue is in memory: the poller fails renders whose planning was lost in a restart.
 */
@Component
public class VideoRenderJobDispatcher {

    private static final int THREADS = 2;
    private static final int QUEUE_CAPACITY = 10;

    private final ThreadPoolTaskExecutor executor;

    public VideoRenderJobDispatcher() {
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(THREADS);
        executor.setMaxPoolSize(THREADS);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix("video-plan-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.initialize();
    }

    /** @throws org.springframework.core.task.TaskRejectedException when the queue is full */
    public void dispatch(Runnable task) {
        executor.execute(task);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
