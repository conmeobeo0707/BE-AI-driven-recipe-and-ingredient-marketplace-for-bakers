package com.manhnv.capstonebakerai.suggestion.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum RecipeSuggestionErrorCode implements ErrorCode {

    INVALID_SUGGESTION_LIMIT(
            "Limit must be between 1 and 5",
            HttpStatus.BAD_REQUEST
    ),
    INVALID_INGREDIENT_SELECTION(
            "Select between 1 and 20 existing ingredients",
            HttpStatus.BAD_REQUEST
    ),
    INVALID_INGREDIENT_AMOUNT(
            "Each amount needs a quantity greater than 0 and at most 100000 together with a published unit",
            HttpStatus.BAD_REQUEST
    );

    private final String message;
    private final HttpStatus httpStatus;
}
