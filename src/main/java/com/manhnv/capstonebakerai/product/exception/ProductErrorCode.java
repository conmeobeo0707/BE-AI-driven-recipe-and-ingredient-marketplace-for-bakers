package com.manhnv.capstonebakerai.product.exception;

import com.manhnv.capstonebakerai.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter @AllArgsConstructor
public enum ProductErrorCode implements ErrorCode {
    NOT_FOUND("Product or category was not found", HttpStatus.NOT_FOUND),
    DUPLICATE_SKU("SKU is already in use", HttpStatus.CONFLICT),
    INVALID_REQUEST("Product request is invalid", HttpStatus.BAD_REQUEST),
    CONFLICT("Product cannot be changed because it conflicts with existing data", HttpStatus.CONFLICT),
    PRODUCT_UNIT_NAME_DUPLICATE("Unit names must be unique within a product", HttpStatus.BAD_REQUEST),
    PRODUCT_BASE_UNIT_INVALID("Exactly one active unit must be the base unit", HttpStatus.BAD_REQUEST),
    PRODUCT_UNIT_WEIGHT_REQUIRED("A positive weight is required for a sale unit", HttpStatus.BAD_REQUEST),
    PRODUCT_UNIT_INACTIVE("Product unit is inactive", HttpStatus.NOT_FOUND),
    PRODUCT_BASE_UNIT_FACTOR_INVALID("Base unit conversion factor must be 1", HttpStatus.BAD_REQUEST),
    PRODUCT_UNIT_REQUIRED("At least one product unit is required", HttpStatus.BAD_REQUEST),
    PRODUCT_UNIT_NOT_FOUND("Product unit not found", HttpStatus.NOT_FOUND),
    PRODUCT_UNIT_DUPLICATE("Duplicate unit ID", HttpStatus.BAD_REQUEST),
    PRODUCT_BASE_UNIT_MISSING("Product has no active base unit", HttpStatus.NOT_FOUND),
    PRODUCT_DISCONTINUED("Product is discontinued", HttpStatus.CONFLICT),
    COMBO_REQUIREMENTS_INCOMPLETE("Combo composition is incomplete", HttpStatus.CONFLICT),
    COMBO_EMPTY("A combo must contain at least one product", HttpStatus.BAD_REQUEST),
    COMBO_CYCLE("Combo composition cannot contain a cycle", HttpStatus.BAD_REQUEST),
    COMBO_ITEM_DUPLICATE("A product can only appear once in a combo", HttpStatus.BAD_REQUEST),
    COMBO_ITEM_NO_BASE_UNIT("Combo component requires an active base unit", HttpStatus.BAD_REQUEST),
    COMBO_ITEM_NO_WEIGHT("Component base unit requires a positive weight", HttpStatus.BAD_REQUEST),
    COMBO_WEIGHT_OUT_OF_RANGE("Combo unit weight must be between 1 and 1000000 grams", HttpStatus.BAD_REQUEST),
    COMBO_EXPIRY_DISCOUNT_NOT_SUPPORTED("Expiry discounts require a product with its own stock lots", HttpStatus.BAD_REQUEST),
    PRODUCT_NOT_COMBO("Product is not a combo", HttpStatus.BAD_REQUEST),
    PRODUCT_STOCK_LIMIT_INVALID("Maximum stock cannot be lower than minimum stock", HttpStatus.BAD_REQUEST),
    PRODUCT_EXPIRY_DISCOUNT_INVALID("Expiry discount requires 0 to 3650 days and a percentage greater than 0 and less than 100", HttpStatus.BAD_REQUEST),
    WHOLESALE_TIER_QUANTITY_INVALID("Wholesale tier quantity is outside the supported range", HttpStatus.BAD_REQUEST),
    WHOLESALE_TIER_DUPLICATE("Wholesale tiers must have unique quantity thresholds", HttpStatus.BAD_REQUEST),
    WHOLESALE_TIER_DISCOUNT_INVALID("Wholesale tier discount is outside the supported range", HttpStatus.BAD_REQUEST),
    STOCK_DATA_INCONSISTENT("Inventory adjustment would make stock negative", HttpStatus.BAD_REQUEST),
    STOCK_QUANTITY_OUT_OF_RANGE("Inventory quantity exceeds the supported range", HttpStatus.BAD_REQUEST),
    PRODUCT_CATEGORY_IN_USE("Product category is in use", HttpStatus.CONFLICT),
    PRODUCT_CATEGORY_NOT_FOUND("Product category not found", HttpStatus.NOT_FOUND),
    PRODUCT_NOT_FOUND("Product not found", HttpStatus.NOT_FOUND),
    PRODUCT_IMAGE_UNAVAILABLE("Product image is unavailable", HttpStatus.BAD_REQUEST),
    KEYWORD_TOO_LONG("Search exceeds the supported length", HttpStatus.BAD_REQUEST);
    private final String message;
    private final HttpStatus httpStatus;
}
