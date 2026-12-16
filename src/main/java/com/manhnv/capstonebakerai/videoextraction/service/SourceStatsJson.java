package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeSourceStatsResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Stores source stats in the job's source_stats column as JSON and reads them back. */
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceStatsJson {

    private final ObjectMapper objectMapper;

    public String write(RecipeSourceStatsResponse stats) {
        return stats == null ? null : objectMapper.writeValueAsString(stats);
    }

    /** Null for older jobs; a value that cannot be read is logged and treated the same way. */
    public RecipeSourceStatsResponse read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, RecipeSourceStatsResponse.class);
        } catch (JacksonException exception) {
            log.warn("Could not read stored source stats: {}", exception.getOriginalMessage());
            return null;
        }
    }
}
