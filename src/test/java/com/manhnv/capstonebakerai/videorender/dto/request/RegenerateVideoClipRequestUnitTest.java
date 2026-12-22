package com.manhnv.capstonebakerai.videorender.dto.request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class RegenerateVideoClipRequestUnitTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private final Validator validator = FACTORY.getValidator();

    @AfterAll
    static void close() {
        FACTORY.close();
    }

    private static RegenerateVideoClipRequest request(String prompt) {
        RegenerateVideoClipRequest request = new RegenerateVideoClipRequest();
        request.setPrompt(prompt);
        return request;
    }

    // UTCID01: blank keeps the current prompt; "fry eggs" is exactly 8 characters and 2 words
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "fry eggs", "whisking eggs"})
    void validatePrompt_blankOrDescriptive_shouldPass(String prompt) {
        assertThat(validator.validate(request(prompt))).isEmpty();
    }

    // UTCID02
    @ParameterizedTest
    @ValueSource(strings = {"ABC", "  ABC      ", "fry egg", "whiskingeggs"})
    void validatePrompt_tooShortOrOneWord_shouldFail(String prompt) {
        assertThat(validator.validate(request(prompt))).extracting("message")
                .containsExactly("prompt must have at least 8 characters and 2 words");
    }
}
