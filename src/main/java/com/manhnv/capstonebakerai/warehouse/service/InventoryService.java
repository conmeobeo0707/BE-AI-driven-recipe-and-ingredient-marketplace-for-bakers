package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.warehouse.dto.StockLotResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StockLine;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;

import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

public interface InventoryService {
    static LocalDateTime orderReservationDeadline(LocalDateTime now) {
        return now.plus(Duration.ofMinutes(15)).truncatedTo(ChronoUnit.SECONDS);
    }

    BigDecimal expiryDiscountQuantity(UUID productId, LocalDate saleThrough, LocalDateTime now, LocalDate until);
    void reserveForOrder(UUID orderId, List<StockLine> lines, LocalDateTime expiresAt);
    LocalDateTime prepareOrderReservation(UUID orderId, List<StockLine> lines);
    void releaseOrderReservation(UUID orderId);
    void deductForOrder(UUID orderId, List<StockLine> lines);

    void restockForOrder(UUID orderId);
    /** {@code limit} null returns every expiring lot. */
    List<StockLotResponse> getExpiringLots(int withinDays, Integer limit);
    List<StockLotResponse> getExpiredLots();
    /** Adds each lot's productName, looked up once for the whole page. Keeps the page's paging data. */
    Page<StockLotResponse> withProductNames(Page<StockLot> lots);
}
