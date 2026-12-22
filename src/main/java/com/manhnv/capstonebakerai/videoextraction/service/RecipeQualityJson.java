package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Stores the quality of a recipe in the job's quality column as JSON and reads it back. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecipeQualityJson {

    private final ObjectMapper objectMapper;

    public String write(RecipeQualityResponse quality) {
        return objectMapper.writeValueAsString(quality);
    }

    /** Null for older jobs; a value that cannot be read is logged and treated the same way. */
    public RecipeQualityResponse read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, RecipeQualityResponse.class);
        } catch (JacksonException exception) {
            log.warn("Could not read stored recipe quality: {}", exception.getOriginalMessage());
            return null;
        }
    }
}
