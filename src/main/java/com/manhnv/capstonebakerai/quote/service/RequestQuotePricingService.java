package com.manhnv.capstonebakerai.quote.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.product.dtos.ProductResponse;
import com.manhnv.capstonebakerai.product.dtos.ProductUnitResponse;
import com.manhnv.capstonebakerai.product.dtos.WholesaleDiscountTier;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.service.ProductPricing;
import com.manhnv.capstonebakerai.product.service.ProductService;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteLinePrice;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuotePricingPreview;
import com.manhnv.capstonebakerai.quote.entity.RequestQuoteDetail;
import com.manhnv.capstonebakerai.quote.mapper.QuoteLookup;
import com.manhnv.capstonebakerai.warehouse.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RequestQuotePricingService {
    private final ProductService productService;
    private final InventoryService inventoryService;

    public RequestQuotePricingPreview preview(List<RequestQuoteDetail> details, QuoteLookup lookup) {
        LocalDateTime now = VnTime.nowUtc();
        return preview(details, lookup, now, VnTime.toVnDate(now));
    }

    public RequestQuotePricingPreview preview(List<RequestQuoteDetail> details, QuoteLookup lookup,
            LocalDateTime now, LocalDate saleThrough) {
        List<PriceableLine> lines = details.stream()
                .map(detail -> resolveLine(detail, lookup))
                .filter(Objects::nonNull)
                // Allocate stock nearing expiry to whole sale units, starting with the smallest units.
                .sorted(Comparator.comparing((PriceableLine line) -> line.unit().getConversionFactor())
                        .thenComparing(line -> line.unit().getUnitId()))
                .toList();
        Map<UUID, BigDecimal> requestedByProduct = new HashMap<>();
        for (PriceableLine line : lines) {
            BigDecimal baseQuantity = line.unit().getConversionFactor().multiply(line.quantity());
            requestedByProduct.merge(line.product().getProductId(), baseQuantity, BigDecimal::add);
        }

        Map<UUID, ProductPrice> pricesByProduct = new HashMap<>();
        Map<UUID, BigDecimal> expiryRemaining = new HashMap<>();
        List<RequestQuoteLinePrice> result = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        for (PriceableLine line : lines) {
            UUID productId = line.product().getProductId();
            ProductPrice price = pricesByProduct.computeIfAbsent(productId,
                    id -> productPrice(line.product(), requestedByProduct.get(id), now, saleThrough));
            expiryRemaining.putIfAbsent(productId, price.expiryQuantity());
            RequestQuoteLinePrice priced = priceLine(line, price, expiryRemaining);
            result.add(priced);
            subtotal = subtotal.add(priced.originalUnitPrice().multiply(line.quantity()));
            discount = discount.add(priced.discountAmount());
        }

        if (result.size() != details.size()) {
            return new RequestQuotePricingPreview(List.copyOf(result), null, null, null);
        }
        return new RequestQuotePricingPreview(List.copyOf(result), subtotal, discount, subtotal.subtract(discount));
    }

    private PriceableLine resolveLine(RequestQuoteDetail detail, QuoteLookup lookup) {
        ProductUnit unit = lookup.units().get(detail.getProductUnitId());
        if (unit == null || unit.getStatus() != UnitStatus.ACTIVE || !unit.isSale()
                || unit.getSellingPrice() == null || unit.getConversionFactor() == null
                || unit.getConversionFactor().signum() <= 0) return null;
        Product product = lookup.products().get(unit.getProductId());
        if (product == null || product.getStatus() == ProductStatus.DISCONTINUE) return null;
        return new PriceableLine(product, unit, BigDecimal.valueOf(detail.getQuantity()));
    }

    private ProductPrice productPrice(Product entity, BigDecimal requestedBaseQuantity,
            LocalDateTime now, LocalDate saleThrough) {
        ProductResponse product = productService.get(entity.getProductId());
        WholesaleDiscountTier tier = product.wholesaleDiscountTiers().stream()
                .filter(candidate -> candidate.minBaseQuantity().compareTo(requestedBaseQuantity) <= 0)
                .max(Comparator.comparing(WholesaleDiscountTier::minBaseQuantity))
                .orElse(null);
        String baseUnitName = product.units().stream()
                .filter(unit -> unit.base() && unit.status() == UnitStatus.ACTIVE)
                .map(ProductUnitResponse::unitName)
                .findFirst().orElse(null);
        LocalDate expiryUntil = entity.hasExpiryDiscount()
                ? VnTime.toVnDate(now).plusDays(entity.getExpiryDiscountWithinDays()) : null;
        BigDecimal expiryQuantity = expiryUntil != null && saleThrough.isAfter(VnTime.toVnDate(now))
                ? inventoryService.expiryDiscountQuantity(entity.getProductId(), saleThrough, now, expiryUntil)
                : product.expiryDiscountQuantity();
        return new ProductPrice(tier, requestedBaseQuantity, expiryQuantity, expiryUntil, baseUnitName,
                product.saleableQuantity().compareTo(requestedBaseQuantity) < 0);
    }

    private RequestQuoteLinePrice priceLine(PriceableLine line, ProductPrice price, Map<UUID, BigDecimal> expiryRemaining) {
        Product product = line.product();
        ProductUnit unit = line.unit();
        BigDecimal productDiscount = product.getDiscountPercent() == null ? BigDecimal.ZERO : product.getDiscountPercent();
        BigDecimal appliedPercent = price.tier() == null ? productDiscount
                : productDiscount.max(price.tier().discountPercent());
        BigDecimal unitPrice = ProductPricing.discountedUnitPrice(unit.getSellingPrice(), appliedPercent);
        BigDecimal expiryPrice = ProductPricing.expiryDiscountUnitPrice(product, unit, unitPrice);
        BigDecimal expiryQuantity = expiryPrice == null ? BigDecimal.ZERO
                : ProductPricing.takeDiscountedQuantity(expiryRemaining, product.getProductId(),
                        unit.getConversionFactor(), line.quantity());
        BigDecimal lineTotal = ProductPricing.lineTotal(unitPrice, expiryPrice, line.quantity(), expiryQuantity);
        BigDecimal originalUnitPrice = ProductPricing.discountedUnitPrice(unit.getSellingPrice(), null);
        BigDecimal originalLineTotal = originalUnitPrice.multiply(line.quantity());
        return new RequestQuoteLinePrice(unit.getUnitId(), line.quantity().intValueExact(), price.requestedBaseQuantity(), price.baseUnitName(),
                price.tier() == null ? null : price.tier().minBaseQuantity(),
                price.tier() == null ? null : price.tier().discountPercent(),
                originalUnitPrice, unitPrice, appliedPercent, expiryQuantity.intValueExact(),
                expiryQuantity.signum() > 0 ? expiryPrice : null, expiryQuantity.signum() > 0 ? price.expiryUntil() : null,
                originalLineTotal.subtract(lineTotal), lineTotal,
                price.insufficientStock());
    }

    private record PriceableLine(Product product, ProductUnit unit, BigDecimal quantity) {}

    private record ProductPrice(WholesaleDiscountTier tier, BigDecimal requestedBaseQuantity, BigDecimal expiryQuantity,
            LocalDate expiryUntil, String baseUnitName, boolean insufficientStock) {}
}
