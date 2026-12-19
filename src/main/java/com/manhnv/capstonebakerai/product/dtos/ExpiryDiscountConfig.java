package com.manhnv.capstonebakerai.product.dtos;

import java.math.BigDecimal;

public record ExpiryDiscountConfig(boolean enabled, Integer withinDays, BigDecimal percent) {}
