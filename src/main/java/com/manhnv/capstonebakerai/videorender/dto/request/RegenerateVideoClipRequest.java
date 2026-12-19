package com.manhnv.capstonebakerai.videorender.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class RegenerateVideoClipRequest {
    /** New English description of what to film (without the camera angle); blank keeps the current one. */
    @Size(max = 300, message = "prompt must be at most 300 characters")
    private String prompt;
}
