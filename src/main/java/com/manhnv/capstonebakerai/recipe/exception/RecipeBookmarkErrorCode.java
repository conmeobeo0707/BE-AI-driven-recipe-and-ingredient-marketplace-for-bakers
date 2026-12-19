package com.manhnv.capstonebakerai.recipe.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum RecipeBookmarkErrorCode implements ErrorCode {

    // Also used when the bookmark belongs to another customer, so other customers' bookmarks stay hidden.
    BOOKMARK_NOT_FOUND("RecipeBookmark not found", HttpStatus.NOT_FOUND),
    BOOKMARK_ALREADY_EXISTS("Bookmark already exists", HttpStatus.CONFLICT),
    CUSTOMER_NOT_FOUND("Customer not found", HttpStatus.NOT_FOUND);

    private final String message;
    private final HttpStatus httpStatus;
}
