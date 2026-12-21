package com.manhnv.capstonebakerai.videorender.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class ShotstackConfig {
    /** Shotstack answers its API calls in a few seconds; past this a call is stuck and would hold up the poller. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration API_READ_TIMEOUT = Duration.ofSeconds(30);
    /** Downloading a finished video (a few tens of MB) takes longer than an API call. */
    public static final Duration DOWNLOAD_READ_TIMEOUT = Duration.ofSeconds(120);

    @Bean
    RestClient shotstackRestClient(
            @Value("${app.shotstack.base-url}") String baseUrl,
            @Value("${app.shotstack.api-key:}") String apiKey) {
        return RestClient.builder()
                .requestFactory(requestFactory(API_READ_TIMEOUT))
                .baseUrl(baseUrl)
                .defaultHeader("x-api-key", apiKey)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /** Connects within {@link #CONNECT_TIMEOUT} and waits at most {@code readTimeout} for the answer. */
    public static SimpleClientHttpRequestFactory requestFactory(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(readTimeout);
        return factory;
    }
}
