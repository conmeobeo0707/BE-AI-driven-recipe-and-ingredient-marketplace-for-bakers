package com.manhnv.capstonebakerai.videorender.dto.response;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Builder
public class VideoActionClipResponse {
    private UUID id;
    private String actionCode;
    private int variant;
    private String prompt;
    private String status;
    private String url;
    private Integer lengthSeconds;
    private String errorMessage;
    private Instant updatedAt;
}
