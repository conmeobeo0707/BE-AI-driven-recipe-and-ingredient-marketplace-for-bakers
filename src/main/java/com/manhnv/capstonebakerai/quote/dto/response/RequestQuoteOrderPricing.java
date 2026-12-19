package com.manhnv.capstonebakerai.quote.dto.response;

import com.manhnv.capstonebakerai.order.dto.response.OrderItemResponse;
import java.math.BigDecimal;
import java.util.List;

public record RequestQuoteOrderPricing(List<OrderItemResponse> items, BigDecimal productsTotal,
        BigDecimal shippingFee, BigDecimal orderDiscountAmount, BigDecimal voucherDiscountAmount, BigDecimal total) {}
