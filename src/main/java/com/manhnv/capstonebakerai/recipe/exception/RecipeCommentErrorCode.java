package com.manhnv.capstonebakerai.recipe.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum RecipeCommentErrorCode implements ErrorCode {

    COMMENT_NOT_FOUND("Comment not found", HttpStatus.NOT_FOUND),
    PARENT_COMMENT_NOT_FOUND("Parent comment not found", HttpStatus.NOT_FOUND),
    RECIPE_NOT_FOUND("Recipe not found", HttpStatus.NOT_FOUND),
    USER_NOT_FOUND("User not found", HttpStatus.NOT_FOUND),
    COMMENT_ACCESS_DENIED("You do not have permission to modify this comment", HttpStatus.FORBIDDEN),
    COMMENT_ALREADY_DELETED("Comment has been deleted", HttpStatus.CONFLICT),
    PARENT_RECIPE_MISMATCH("Parent comment belongs to a different recipe", HttpStatus.BAD_REQUEST);

    private final String message;
    private final HttpStatus httpStatus;
}
