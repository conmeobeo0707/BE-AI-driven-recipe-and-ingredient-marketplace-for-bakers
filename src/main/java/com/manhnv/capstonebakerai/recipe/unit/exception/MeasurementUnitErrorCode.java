package com.manhnv.capstonebakerai.recipe.unit.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum MeasurementUnitErrorCode implements ErrorCode {

    INVALID_UNIT_NAME("Unit name must contain letters or numbers and be at most 50 characters", HttpStatus.BAD_REQUEST),
    UNIT_NOT_FOUND("Unit not found", HttpStatus.NOT_FOUND),
    ALIAS_NOT_FOUND("Unit alias not found", HttpStatus.NOT_FOUND),
    ALIAS_ALREADY_EXISTS("This alias already exists for the unit", HttpStatus.CONFLICT),
    NAME_ALREADY_IN_USE("This name already belongs to another unit", HttpStatus.CONFLICT),
    DUPLICATE_NAMES_IN_REQUEST("The same name appears more than once in the request", HttpStatus.CONFLICT),
    UNIT_IN_USE("Unit is used by recipes and cannot be deleted", HttpStatus.CONFLICT);

    private final String message;
    private final HttpStatus httpStatus;
}
