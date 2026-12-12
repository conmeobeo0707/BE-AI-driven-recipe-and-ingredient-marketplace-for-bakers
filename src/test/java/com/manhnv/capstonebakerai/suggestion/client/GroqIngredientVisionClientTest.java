package com.manhnv.capstonebakerai.suggestion.client;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.suggestion.client.GroqIngredientVisionClient.DetectedIngredient;
import com.manhnv.capstonebakerai.suggestion.config.IngredientVisionProperties;
import com.manhnv.capstonebakerai.suggestion.exception.IngredientImageErrorCode;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cases for GroqIngredientVisionClient.parseResponse (reading the model's answer, no HTTP call).
 * UTCID numbers match sheet "ParseIngredientRecognition" in Report5_Unit Test.
 */
public class GroqIngredientVisionClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final GroqIngredientVisionClient client =
            new GroqIngredientVisionClient(new IngredientVisionProperties(), objectMapper);

    /** Wraps the model's JSON answer in a Groq chat-completion envelope. */
    private String envelope(String content) {
        return objectMapper.writeValueAsString(Map.of("choices", List.of(Map.of(
                "finish_reason", "stop",
                "message", Map.of("content", content)))));
    }

    private DetectedIngredient parseOne(String ingredientJson) {
        List<DetectedIngredient> result = client.parseResponse(envelope("{\"ingredients\":[" + ingredientJson + "]}"));
        assertThat(result).hasSize(1);
        return result.getFirst();
    }

    // UTCID01
    @Test
    void parseResponse_countedQuantityAndUnit_shouldKeepBoth() {
        DetectedIngredient egg = parseOne("""
                {"name":"egg","nameVi":"trứng gà","uncertain":false,"quantity":3,"unit":"quả"}""");

        assertThat(egg.name()).isEqualTo("egg");
        assertThat(egg.uncertain()).isFalse();
        assertThat(egg.quantity()).isEqualByComparingTo("3");
        assertThat(egg.unit()).isEqualTo("quả");
    }

    // UTCID02
    @Test
    void parseResponse_nullQuantityAndUnit_shouldKeepIngredientWithoutAmount() {
        DetectedIngredient flour = parseOne("""
                {"name":"flour","nameVi":"bột mì","uncertain":false,"quantity":null,"unit":null}""");

        assertThat(flour.name()).isEqualTo("flour");
        assertThat(flour.quantity()).isNull();
        assertThat(flour.unit()).isNull();
    }

    // UTCID03
    @Test
    void parseResponse_numericTextWithComma_shouldBeReadAsNumber() {
        DetectedIngredient milk = parseOne("""
                {"name":"milk","nameVi":"sữa","uncertain":false,"quantity":"1,5","unit":" l "}""");

        assertThat(milk.quantity()).isEqualByComparingTo("1.5");
        assertThat(milk.unit()).isEqualTo("l");
    }

    // UTCID04
    @Test
    void parseResponse_nonNumericQuantity_shouldDropOnlyTheAmount() {
        DetectedIngredient egg = parseOne("""
                {"name":"egg","nameVi":"trứng","uncertain":false,"quantity":"about 3","unit":"quả"}""");

        assertThat(egg.name()).isEqualTo("egg");
        assertThat(egg.quantity()).isNull();
        assertThat(egg.unit()).isNull();
    }

    // UTCID05
    @Test
    void parseResponse_zeroOrNegativeQuantity_shouldDropTheAmount() {
        List<DetectedIngredient> result = client.parseResponse(envelope("""
                {"ingredients":[{"name":"egg","quantity":0,"unit":"quả"},{"name":"sugar","quantity":-200,"unit":"g"}]}"""));

        assertThat(result).extracting(DetectedIngredient::quantity).containsOnlyNulls();
        assertThat(result).extracting(DetectedIngredient::unit).containsOnlyNulls();
    }

    // UTCID06
    @Test
    void parseResponse_quantityAboveLimit_shouldDropTheAmount() {
        DetectedIngredient sugar = parseOne("""
                {"name":"sugar","quantity":200000,"unit":"g"}""");

        assertThat(sugar.quantity()).isNull();
    }

    // UTCID07
    @Test
    void parseResponse_unitWithoutQuantity_shouldDropTheUnit() {
        DetectedIngredient butter = parseOne("""
                {"name":"butter","quantity":null,"unit":"g"}""");

        assertThat(butter.unit()).isNull();
    }

    // UTCID08
    @Test
    void parseResponse_moreThanThreeDecimals_shouldRoundAndDropAmountsThatRoundToZero() {
        List<DetectedIngredient> result = client.parseResponse(envelope("""
                {"ingredients":[{"name":"salt","quantity":0.3336,"unit":"kg"},{"name":"yeast","quantity":0.0004,"unit":"kg"},\
                {"name":"sugar","quantity":0.005,"unit":"kg"}]}"""));

        assertThat(result.get(0).quantity()).isEqualByComparingTo("0.334");
        assertThat(result.get(1).quantity()).isNull();
        assertThat(result.get(2).quantity()).isEqualByComparingTo("0.005");
    }

    // UTCID09
    @Test
    void parseResponse_oldShapeWithoutAmountOrUncertain_shouldTreatAsUncertainWithoutAmount() {
        DetectedIngredient sugar = parseOne("""
                {"name":"sugar","nameVi":"đường"}""");

        assertThat(sugar.uncertain()).isTrue();
        assertThat(sugar.quantity()).isNull();
        assertThat(sugar.unit()).isNull();
    }

    // UTCID10
    @Test
    void parseResponse_unitLongerThanThirtyCharacters_shouldKeepQuantityAndDropUnit() {
        DetectedIngredient egg = parseOne("""
                {"name":"egg","quantity":2,"unit":"%s"}""".formatted("x".repeat(31)));

        assertThat(egg.quantity()).isEqualByComparingTo("2");
        assertThat(egg.unit()).isNull();
    }

    // UTCID11
    @Test
    void parseResponse_answerWithoutIngredientsList_shouldThrowInvalidResponse() {
        assertThatThrownBy(() -> client.parseResponse(envelope("{\"items\":[]}")))
                .isInstanceOf(AppException.class)
                .extracting(exception -> ((AppException) exception).getErrorCode())
                .isEqualTo(IngredientImageErrorCode.VISION_INVALID_RESPONSE);
    }
}
