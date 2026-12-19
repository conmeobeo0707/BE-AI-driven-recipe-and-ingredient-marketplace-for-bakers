package com.manhnv.capstonebakerai.warehouse.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface ExpiryDiscountAvailability {
    LocalDate getNearestExpiryDate();
    BigDecimal getDiscountQuantity();
}
