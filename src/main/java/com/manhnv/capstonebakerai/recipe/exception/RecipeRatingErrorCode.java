package com.manhnv.capstonebakerai.recipe.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum RecipeRatingErrorCode implements ErrorCode {

    // Also used when the rating belongs to another customer, so other customers' ratings stay hidden.
    RATING_NOT_FOUND("RecipeRating not found", HttpStatus.NOT_FOUND),
    RATING_ALREADY_EXISTS("Rating already exists", HttpStatus.CONFLICT),
    RATING_SCORE_REQUIRED("Rating score is required", HttpStatus.BAD_REQUEST),
    INVALID_RATING_SCORE("Rating score must be from 1 to 5", HttpStatus.BAD_REQUEST),
    CUSTOMER_NOT_FOUND("Customer not found", HttpStatus.NOT_FOUND);

    private final String message;
    private final HttpStatus httpStatus;
}
