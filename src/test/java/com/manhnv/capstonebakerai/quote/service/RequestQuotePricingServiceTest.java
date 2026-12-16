package com.manhnv.capstonebakerai.quote.service;

import com.manhnv.capstonebakerai.product.dtos.ProductResponse;
import com.manhnv.capstonebakerai.product.dtos.ProductUnitResponse;
import com.manhnv.capstonebakerai.product.dtos.WholesaleDiscountTier;
import com.manhnv.capstonebakerai.product.entities.Product;
import com.manhnv.capstonebakerai.product.entities.ProductUnit;
import com.manhnv.capstonebakerai.product.entities.UnitStatus;
import com.manhnv.capstonebakerai.product.service.ProductService;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuoteLinePrice;
import com.manhnv.capstonebakerai.quote.dto.response.RequestQuotePricingPreview;
import com.manhnv.capstonebakerai.quote.entity.RequestQuoteDetail;
import com.manhnv.capstonebakerai.quote.mapper.QuoteLookup;
import com.manhnv.capstonebakerai.warehouse.service.InventoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RequestQuotePricingServiceTest {
    private final ProductService products = mock(ProductService.class);
    private final InventoryService inventory = mock(InventoryService.class);
    private final RequestQuotePricingService service = new RequestQuotePricingService(products, inventory);

    @ParameterizedTest
    @CsvSource({"9, 0", "10, 5", "24, 5", "25, 8", "50, 12"})
    void selectsHighestReachedTierAtQuantityBoundaries(int quantity, int percent) {
        Product product = product();
        ProductUnit unit = unit(product, 1, 100000);
        stubAvailability(product, "100", "0", tier("10", "5"), tier("25", "8"), tier("50", "12"));

        var preview = service.preview(List.of(item(unit, quantity)), lookup(product, unit));

        assertThat(preview.items().getFirst().appliedDiscountPercent()).isEqualByComparingTo(BigDecimal.valueOf(percent));
        assertThat(preview.productsTotal()).isEqualByComparingTo(BigDecimal.valueOf((100000L - 1000L * percent) * quantity));
    }

    @Test
    void combinesUnitsOfSameProductAndPricesDifferentProductsSeparately() {
        Product almonds = product();
        Product flour = product();
        ProductUnit bag = unit(almonds, 1, 80000);
        ProductUnit box = unit(almonds, 5, 330000);
        ProductUnit flourBag = unit(flour, 1, 50000);
        stubAvailability(almonds, "26", "0", tier("10", "5"), tier("25", "8"));
        stubAvailability(flour, "10", "0", tier("10", "25"));
        var lookup = new QuoteLookup(Map.of(bag.getUnitId(), bag, box.getUnitId(), box, flourBag.getUnitId(), flourBag),
                Map.of(almonds.getProductId(), almonds, flour.getProductId(), flour));

        var preview = service.preview(List.of(item(box, 4), item(bag, 5), item(flourBag, 1)), lookup);

        assertThat(price(preview, box).requestedBaseQuantity()).isEqualByComparingTo("25");
        assertThat(price(preview, bag).wholesaleDiscountPercent()).isEqualByComparingTo("8");
        assertThat(price(preview, flourBag).wholesaleDiscountPercent()).isNull();
        assertThat(preview.productsTotal()).isEqualByComparingTo("1632400");
        assertThat(preview.discountAmount()).isEqualByComparingTo("137600");
        verify(products).get(almonds.getProductId());
    }

    @Test
    void showsBestDiscountPerQuantityAndKeepsPreviewWhenStockIsShort() {
        Product product = product();
        product.setDiscountPercent(new BigDecimal("10"));
        product.setExpiryDiscountWithinDays(7);
        product.setExpiryDiscountPercent(new BigDecimal("20"));
        ProductUnit bag = unit(product, 1, 50000);
        stubAvailability(product, "7", "6", tier("5", "8"));

        var preview = service.preview(List.of(item(bag, 8)), lookup(product, bag));
        var price = preview.items().getFirst();

        assertThat(price.wholesaleDiscountPercent()).isEqualByComparingTo("8");
        assertThat(price.appliedDiscountPercent()).isEqualByComparingTo("10");
        assertThat(price.expiryDiscountQuantity()).isEqualTo(6);
        assertThat(price.expiryDiscountUnitPrice()).isEqualByComparingTo("40000");
        assertThat(price.insufficientStock()).isTrue();
        assertThat(preview.productsTotal()).isEqualByComparingTo("330000");
    }

    @Test
    void sharesExpiryQuantityBetweenUnitsAndKeepsStrongerWholesalePrice() {
        Product product = product();
        product.setExpiryDiscountWithinDays(7);
        product.setExpiryDiscountPercent(new BigDecimal("20"));
        ProductUnit bag = unit(product, 1, 50000);
        ProductUnit box = unit(product, 5, 250000);
        stubAvailability(product, "15", "6", tier("5", "8"), tier("10", "25"));
        QuoteLookup lookup = new QuoteLookup(Map.of(bag.getUnitId(), bag, box.getUnitId(), box),
                Map.of(product.getProductId(), product));

        var mixed = service.preview(List.of(item(box, 1), item(bag, 1)), lookup);
        assertThat(price(mixed, bag).expiryDiscountQuantity()).isEqualTo(1);
        assertThat(price(mixed, box).expiryDiscountQuantity()).isEqualTo(1);
        assertThat(mixed.productsTotal()).isEqualByComparingTo("240000");

        var wholesale = service.preview(List.of(item(box, 2), item(bag, 1)), lookup);
        assertThat(wholesale.items()).allMatch(line -> line.expiryDiscountQuantity() == 0);
        assertThat(wholesale.productsTotal()).isEqualByComparingTo("412500");
    }

    @Test
    void incompleteQuoteKeepsAvailableLinePricesWithoutShowingAPartialTotal() {
        Product product = product();
        ProductUnit available = unit(product, 1, 50000);
        ProductUnit missing = unit(product, 2, 100000);
        stubAvailability(product, "4", "0");

        var preview = service.preview(List.of(item(available, 2), item(missing, 1)), lookup(product, available));

        assertThat(preview.items()).hasSize(1);
        assertThat(preview.items().getFirst().lineTotal()).isEqualByComparingTo("100000");
        assertThat(preview.productsTotal()).isNull();
    }

    private void stubAvailability(Product product, String saleable, String expiry, WholesaleDiscountTier... tiers) {
        var response = mock(ProductResponse.class);
        when(response.wholesaleDiscountTiers()).thenReturn(List.of(tiers));
        when(response.saleableQuantity()).thenReturn(new BigDecimal(saleable));
        when(response.expiryDiscountQuantity()).thenReturn(new BigDecimal(expiry));
        when(response.units()).thenReturn(List.of(new ProductUnitResponse(UUID.randomUUID(), "kg", BigDecimal.ONE,
                true, true, BigDecimal.ONE, UnitStatus.ACTIVE, 1000, BigDecimal.ONE)));
        when(products.get(product.getProductId())).thenReturn(response);
    }

    private static RequestQuoteLinePrice price(RequestQuotePricingPreview preview, ProductUnit unit) {
        return preview.items().stream().filter(line -> line.productUnitId().equals(unit.getUnitId())).findFirst().orElseThrow();
    }

    private static QuoteLookup lookup(Product product, ProductUnit unit) {
        return new QuoteLookup(Map.of(unit.getUnitId(), unit), Map.of(product.getProductId(), product));
    }

    private static WholesaleDiscountTier tier(String min, String percent) {
        return new WholesaleDiscountTier(new BigDecimal(min), new BigDecimal(percent));
    }

    private static Product product() {
        Product product = new Product();
        product.setProductId(UUID.randomUUID());
        return product;
    }

    private static ProductUnit unit(Product product, int conversionFactor, int sellingPrice) {
        ProductUnit unit = new ProductUnit();
        unit.setUnitId(UUID.randomUUID());
        unit.setProductId(product.getProductId());
        unit.setConversionFactor(BigDecimal.valueOf(conversionFactor));
        unit.setSellingPrice(BigDecimal.valueOf(sellingPrice));
        return unit;
    }

    private static RequestQuoteDetail item(ProductUnit unit, int quantity) {
        return RequestQuoteDetail.builder().productUnitId(unit.getUnitId()).quantity(quantity).build();
    }
}
