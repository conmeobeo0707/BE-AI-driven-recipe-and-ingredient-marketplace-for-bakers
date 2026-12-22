package com.manhnv.capstonebakerai.videorender.dto.request;

import jakarta.validation.constraints.AssertTrue;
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

    /** Stops throwaway prompts such as "ABC" from spending credits. */
    @AssertTrue(message = "prompt must have at least 8 characters and 2 words")
    private boolean isPromptDescriptive() {
        if (prompt == null || prompt.isBlank()) return true;
        String text = prompt.strip();
        return text.length() >= 8 && text.split("\\s+").length >= 2;
    }
}
