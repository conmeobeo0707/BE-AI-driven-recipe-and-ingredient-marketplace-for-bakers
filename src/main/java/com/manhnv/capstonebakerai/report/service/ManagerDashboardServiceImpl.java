package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse.SlowItem;
import com.manhnv.capstonebakerai.report.dto.response.TopProductsResponse;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository.InventoryTotals;
import com.manhnv.capstonebakerai.report.support.VnDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ManagerDashboardServiceImpl implements ManagerDashboardService {

    private final ManagerDashboardRepository repository;

    @Override
    @Transactional(readOnly = true)
    public TopProductsResponse getTopProducts(LocalDate from, LocalDate to, int limit) {
        VnDateRange range = VnDateRange.of(from, to);
        List<TopProductsResponse.Item> items = repository
                .findTopProducts(range.startUtc(), range.endUtc(), limit).stream()
                .map(row -> new TopProductsResponse.Item(
                        row.getProductId(), row.getName(), row.getCategoryName(), row.getImageUrl(),
                        row.getOrderCount(), scale(row.getBaseQuantity()), row.getBaseUnitName(),
                        scale(row.getRevenue())))
                .toList();
        return new TopProductsResponse(range.from(), range.to(), items);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryHealthResponse getInventoryHealth() {
        LocalDate today = LocalDate.now(VnDateRange.VN);
        LocalDateTime soldBefore = LocalDateTime.now(ZoneOffset.UTC).minusDays(DashboardThresholds.SLOW_ITEM_DAYS);

        InventoryTotals totals = repository.findInventoryTotals(
                today, today.plusDays(DashboardThresholds.STOCK_EXPIRING_DAYS));
        List<SlowItem> slowItems = repository
                .findSlowItems(soldBefore, DashboardThresholds.SLOW_ITEM_LIMIT).stream()
                .map(row -> new SlowItem(
                        row.getProductId(), row.getName(), scale(row.getQuantity()), scale(row.getStockValue()),
                        row.getNearestExpiry(),
                        row.getLastSoldAt() == null ? null : VnTime.toVn(row.getLastSoldAt()).toLocalDate()))
                .toList();
        return new InventoryHealthResponse(
                totals.getLowStockCount(), scale(totals.getStockValue()),
                scale(totals.getExpiredValue()), scale(totals.getExpiringValue()), slowItems);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
