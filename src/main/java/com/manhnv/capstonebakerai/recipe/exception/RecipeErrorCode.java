package com.manhnv.capstonebakerai.recipe.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum RecipeErrorCode implements ErrorCode {

    RECIPE_NOT_FOUND("Recipe not found", HttpStatus.NOT_FOUND),
    RECIPE_ACCESS_DENIED("You do not have permission to modify this recipe", HttpStatus.FORBIDDEN),
    RECIPE_NOT_PUBLISHED("Recipe not found or not published", HttpStatus.NOT_FOUND),
    INVALID_RECIPE_STATUS("Recipe status can only be changed to PUBLISHED, HIDDEN or DRAFT", HttpStatus.BAD_REQUEST),
    PERSONAL_STATUS_LOCKED("Only the owner can mark a recipe as personal", HttpStatus.FORBIDDEN),
    USER_NOT_FOUND("User not found", HttpStatus.NOT_FOUND),
    RECIPE_STEP_NOT_FOUND("Recipe step not found", HttpStatus.NOT_FOUND),
    RECIPE_STEP_INGREDIENT_NOT_FOUND("Recipe step ingredient not found", HttpStatus.NOT_FOUND),
    RECIPE_STEP_TOOL_NOT_FOUND("Recipe step tool not found", HttpStatus.NOT_FOUND),
    RECIPE_INGREDIENT_NOT_FOUND("Recipe ingredient not found", HttpStatus.NOT_FOUND),
    RECIPE_TOOL_NOT_FOUND("Recipe tool not found", HttpStatus.NOT_FOUND),
    STEP_INGREDIENT_DUPLICATE("Ingredient already exists in this step", HttpStatus.BAD_REQUEST),
    STEP_TOOL_DUPLICATE("Tool already exists in this step", HttpStatus.BAD_REQUEST),
    DUPLICATE_ITEM_IDS("The same item appears more than once", HttpStatus.BAD_REQUEST),
    STEP_QUANTITY_EXCEEDS_RECIPE("Quantity used in steps exceeds the recipe quantity", HttpStatus.BAD_REQUEST),
    STEP_QUANTITY_MISMATCH("Total quantity across steps must equal the recipe quantity", HttpStatus.BAD_REQUEST),
    STEP_UNIT_NOT_CONVERTIBLE("The unit of a step ingredient cannot be converted to the recipe unit", HttpStatus.BAD_REQUEST),
    STEP_QUANTITY_TOO_SMALL_FOR_UNIT("A step quantity is too small for the recipe unit", HttpStatus.BAD_REQUEST),
    STEP_DURATION_MISMATCH("Total step duration must equal the recipe time", HttpStatus.BAD_REQUEST),
    STEP_ITEM_NOT_IN_RECIPE("Step item is not part of the recipe", HttpStatus.BAD_REQUEST),
    RECIPE_ITEM_USED_BY_STEPS("Item is still used by steps of this recipe", HttpStatus.BAD_REQUEST),
    RECIPE_QUANTITY_BELOW_STEP_USAGE("Recipe quantity is less than the quantity used by steps", HttpStatus.BAD_REQUEST),
    RECIPE_PDF_EXPORT_FAILED("Could not export recipe to PDF", HttpStatus.INTERNAL_SERVER_ERROR),
    STEP_NUMBER_DUPLICATE("Step number already exists in recipe", HttpStatus.BAD_REQUEST),
    STEP_NUMBER_NOT_CONTINUOUS("Step number must be continuous starting from 1", HttpStatus.BAD_REQUEST),
    MEDIA_IDS_CONTAIN_NULL("Media IDs cannot contain null values", HttpStatus.BAD_REQUEST),
    DUPLICATE_MEDIA_IDS("Media IDs cannot contain duplicates", HttpStatus.BAD_REQUEST),
    MEDIA_NOT_FOUND("Media not found", HttpStatus.NOT_FOUND),
    MEDIA_TYPE_MISMATCH("Media has the wrong type", HttpStatus.BAD_REQUEST),
    MEDIA_ALREADY_ATTACHED("Media is already attached to another resource", HttpStatus.CONFLICT);

    private final String message;
    private final HttpStatus httpStatus;
}
