package com.manhnv.capstonebakerai.quote.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record RequestQuotePricingPreview(
        List<RequestQuoteLinePrice> items,
        BigDecimal subtotalBeforeDiscount,
        BigDecimal discountAmount,
        BigDecimal productsTotal
) {}
