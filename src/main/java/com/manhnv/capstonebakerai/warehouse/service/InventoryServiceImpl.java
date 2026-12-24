package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;

import com.manhnv.capstonebakerai.warehouse.dto.StockLotResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StockLine;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class InventoryServiceImpl implements InventoryService {
    private final StockOutService stockOutService;
    private final StockLotRepository stockLots;

    public InventoryServiceImpl(StockOutService stockOutService, StockLotRepository stockLots) {
        this.stockOutService = stockOutService;
        this.stockLots = stockLots;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal expiryDiscountQuantity(UUID productId, LocalDate saleThrough, LocalDateTime now, LocalDate until) {
        return stockLots.expiryDiscountAvailability(productId, saleThrough, now, until).getDiscountQuantity();
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockLotResponse> getExpiringLots(int withinDays, Integer limit) {
        LocalDate today = VnTime.today();
        return stockLots.findExpiringLots(LotStatus.STORAGE, today, today.plusDays(withinDays),
                limit == null ? Limit.unlimited() : Limit.of(limit));
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockLotResponse> getExpiredLots() {
        return stockLots.findExpiredLots(List.of(LotStatus.STORAGE, LotStatus.EXPIRED), VnTime.today());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<StockLotResponse> withProductNames(Page<StockLot> lots) {
        List<UUID> productIds = lots.getContent().stream().map(StockLot::getProductId).distinct().toList();
        Map<UUID, String> names = productIds.isEmpty() ? Map.of()
                : stockLots.findProductNames(productIds).stream().collect(Collectors.toMap(
                        StockLotRepository.ProductNameView::getProductId,
                        StockLotRepository.ProductNameView::getName));
        return lots.map(lot -> StockLotResponse.of(lot, names.get(lot.getProductId())));
    }

    @Override
    public void reserveForOrder(UUID orderId, List<StockLine> lines, LocalDateTime expiresAt) {
        stockOutService.reserveForOrder(orderId, lines, expiresAt);
    }

    @Override
    public LocalDateTime prepareOrderReservation(UUID orderId, List<StockLine> lines) {
        return stockOutService.prepareOrderReservation(orderId, lines);
    }

    @Override
    public void releaseOrderReservation(UUID orderId) {
        stockOutService.releaseOrderReservation(orderId);
    }

    @Override
    @Transactional
    public void deductForOrder(UUID orderId, List<StockLine> lines) {
        stockOutService.processSaleOrder(orderId, lines);
    }

    @Override
    @Transactional
    public void restockForOrder(UUID orderId) {
        stockOutService.cancelSaleOrder(orderId);
    }
}
