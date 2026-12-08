package com.manhnv.capstonebakerai.allergen.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum AllergenErrorCode implements ErrorCode {
    ALLERGEN_NOT_FOUND("Allergen was not found", HttpStatus.NOT_FOUND),
    ALLERGEN_NAME_ALREADY_EXISTS("An allergen with this name already exists", HttpStatus.CONFLICT),
    INVALID_ALLERGEN_SELECTION("One or more selected allergens are invalid", HttpStatus.BAD_REQUEST);

    private final String message;
    private final HttpStatus httpStatus;
}
