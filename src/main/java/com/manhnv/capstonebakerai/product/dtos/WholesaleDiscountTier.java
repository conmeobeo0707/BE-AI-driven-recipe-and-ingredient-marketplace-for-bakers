package com.manhnv.capstonebakerai.product.dtos;

import java.math.BigDecimal;

public record WholesaleDiscountTier(BigDecimal minBaseQuantity, BigDecimal discountPercent) {}
