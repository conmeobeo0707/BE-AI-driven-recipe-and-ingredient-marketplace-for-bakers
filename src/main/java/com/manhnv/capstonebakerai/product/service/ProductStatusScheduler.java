package com.manhnv.capstonebakerai.product.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.repository.ProductRepository;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import com.manhnv.capstonebakerai.warehouse.enums.StockReservationStatus;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockReservationItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProductStatusScheduler implements ApplicationRunner {
    private static final int BATCH_SIZE = 100;
    private final ProductRepository products;
    private final ProductService productService;
    private final StockLotRepository stockLots;
    private final StockReservationItemRepository reservationItems;
    private LocalDateTime checkedThrough;

    @Override
    public synchronized void run(ApplicationArguments args) {
        LocalDateTime startedAt = VnTime.nowUtc();
        refreshInBatches(products.findIdsWithDifferentStatus(ProductStatus.DISCONTINUE));
        checkedThrough = startedAt;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    public synchronized void refreshExpiredAvailability() {
        LocalDateTime now = VnTime.nowUtc();
        if (checkedThrough == null || !now.isAfter(checkedThrough)) return;

        Set<UUID> affected = new TreeSet<>(reservationItems.findProductIdsWithNewlyExpiredReservations(
                StockReservationStatus.ACTIVE, checkedThrough, now));
        if (VnTime.toVnDate(now).isAfter(VnTime.toVnDate(checkedThrough))) {
            affected.addAll(stockLots.findProductIdsWithNewlyExpiredLots(
                    LotStatus.STORAGE, VnTime.toVnDate(checkedThrough), VnTime.toVnDate(now)));
        }
        refreshInBatches(List.copyOf(affected));
        checkedThrough = now;
    }

    private void refreshInBatches(List<UUID> productIds) {
        for (int start = 0; start < productIds.size(); start += BATCH_SIZE) {
            productService.refreshStatuses(productIds.subList(start, Math.min(start + BATCH_SIZE, productIds.size())));
        }
    }
}
