package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import com.manhnv.capstonebakerai.warehouse.enums.StockReservationStatus;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockReservationItemRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.mockito.Mockito.*;

class ProductStatusSchedulerTest {
    private final ProductRepository products = mock(ProductRepository.class);
    private final ProductService productService = mock(ProductService.class);
    private final StockLotRepository lots = mock(StockLotRepository.class);
    private final StockReservationItemRepository reservations = mock(StockReservationItemRepository.class);
    private final ProductStatusScheduler scheduler = new ProductStatusScheduler(products, productService, lots, reservations);

    @Test
    void startupRefreshesExistingProducts() {
        UUID productId = UUID.randomUUID();
        when(products.findIdsWithDifferentStatus(ProductStatus.DISCONTINUE)).thenReturn(List.of(productId));

        scheduler.run(null);

        verify(productService).refreshStatuses(List.of(productId));
    }

    @Test
    void refreshesProductsWhenLotsOrReservationsExpire() {
        UUID lotProduct = UUID.randomUUID();
        UUID both = UUID.randomUUID();
        LocalDateTime previous = LocalDateTime.now().minusDays(1);
        ReflectionTestUtils.setField(scheduler, "checkedThrough", previous);
        when(reservations.findProductIdsWithNewlyExpiredReservations(eq(StockReservationStatus.ACTIVE), eq(previous), any()))
                .thenReturn(List.of(both));
        when(lots.findProductIdsWithNewlyExpiredLots(eq(LotStatus.STORAGE), eq(previous.toLocalDate()), any()))
                .thenReturn(List.of(lotProduct, both));

        scheduler.refreshExpiredAvailability();

        verify(productService).refreshStatuses(Stream.of(lotProduct, both).sorted().toList());
        verifyNoInteractions(products);
    }
}
