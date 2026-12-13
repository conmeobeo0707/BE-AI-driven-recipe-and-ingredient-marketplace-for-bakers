package com.manhnv.capstonebakerai.order.dto.request;

import com.manhnv.capstonebakerai.order.enums.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record QuoteShippingRatesRequest(
        @NotNull UUID requestQuoteId,
        @NotBlank @Size(max = 64) String priceToken,
        @NotNull PaymentMethod paymentMethod,
        @NotBlank String provinceCode,
        @NotBlank String districtCode,
        @NotBlank String wardCode
) {}
