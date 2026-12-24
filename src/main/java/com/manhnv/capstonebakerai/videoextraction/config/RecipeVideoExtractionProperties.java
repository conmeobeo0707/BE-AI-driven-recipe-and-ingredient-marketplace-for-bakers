package com.manhnv.capstonebakerai.videoextraction.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.recipe-video-extraction")
public class RecipeVideoExtractionProperties {

    private boolean enabled = false;

    private String apiKey = "";

    private String model = "gemini-flash-latest";

    private List<String> fallbackModels = List.of("gemini-3.5-flash", "gemini-flash-lite-latest", "gemini-3.8-flash");

    private int maxAttemptsPerModel = 2;

    private Duration retryBackoff = Duration.ofSeconds(3);

    private Duration processingTimeout = Duration.ofMinutes(5);

    private Duration generateTimeout = Duration.ofMinutes(4);

    private int maxOutputTokens = 65536;

    private long maxVideoBytes = 100L * 1024 * 1024;

    /** Longest video Gemini is asked to analyze. */
    private Duration maxVideoDuration = Duration.ofMinutes(10);

    private int jobConcurrency = 2;

    private int jobQueueCapacity = 10;

    /** Longest a job may wait in the queue, counted from its creation. */
    private Duration queueTimeout = Duration.ofMinutes(30);

    /** Longest a job may run, counted from when it left the queue. */
    private Duration jobTimeout = Duration.ofMinutes(30);

    private Duration busyRetryAfter = Duration.ofMinutes(2);
}
