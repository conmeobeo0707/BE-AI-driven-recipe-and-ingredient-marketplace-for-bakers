package com.manhnv.capstonebakerai.catalog.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum RecipeCatalogErrorCode implements ErrorCode {

    NAME_REQUIRED("Name is required", HttpStatus.BAD_REQUEST),
    TOOL_NAME_ALREADY_EXISTS("Tool already exists", HttpStatus.CONFLICT),
    CATEGORY_NAME_ALREADY_EXISTS("Category already exists", HttpStatus.CONFLICT),
    TOOL_NOT_FOUND("Tool not found", HttpStatus.NOT_FOUND),
    TOOL_IN_USE("Tool is used by recipes and cannot be deleted", HttpStatus.CONFLICT),
    CATEGORY_NOT_FOUND("Recipe category not found", HttpStatus.NOT_FOUND),
    CATEGORY_IN_USE("Recipe category is used by recipes and cannot be deleted", HttpStatus.CONFLICT),
    ALREADY_PUBLISHED("This item is already published", HttpStatus.CONFLICT),
    NOT_PUBLISHED("This item has not been approved yet", HttpStatus.BAD_REQUEST),
    STATUS_FORBIDDEN("Only staff can view items that are not published", HttpStatus.FORBIDDEN);

    private final String message;
    private final HttpStatus httpStatus;
}
