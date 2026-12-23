package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.common.helper.VnTime;
import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import com.manhnv.capstonebakerai.order.exception.OrderErrorCode;
import com.manhnv.capstonebakerai.report.exception.ReportErrorCode;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.CashFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.DiscountReportResponse;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse.SlowItem;
import com.manhnv.capstonebakerai.report.dto.response.OrderIssuesResponse;
import com.manhnv.capstonebakerai.report.dto.response.TopProductsResponse;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository.CashFlowRow;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository.InventoryTotals;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository.OrderOutcome;
import com.manhnv.capstonebakerai.report.support.Percentages;
import com.manhnv.capstonebakerai.report.support.VnDateRange;
import com.manhnv.capstonebakerai.support.enums.RequestReason;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

    @Override
    @Transactional(readOnly = true)
    public DiscountReportResponse getDiscounts(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.of(from, to);
        return new DiscountReportResponse(range.from(), range.to(),
                repository.findVoucherDiscounts(range.startUtc(), range.endUtc()).stream()
                        .map(row -> new DiscountReportResponse.VoucherDiscount(
                                row.getCode(), row.getOrderCount(), scale(row.getDiscount()), scale(row.getRevenue())))
                        .toList(),
                repository.findStaffDiscounts(range.startUtc(), range.endUtc()).stream()
                        .map(row -> new DiscountReportResponse.StaffDiscount(
                                row.getUserId(), row.getFullName(), row.getOrderCount(), row.getDiscountedOrders(),
                                scale(row.getDiscount()), Percentages.of(row.getDiscount(), row.getGoodsValue())))
                        .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public OrderIssuesResponse getOrderIssues(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.of(from, to);
        OrderOutcome outcome = repository.findOrderOutcome(range.startUtc(), range.endUtc());
        List<OrderIssuesResponse.RequestGroup> requests =
                repository.findSupportRequests(range.startUtc(), range.endUtc()).stream()
                        .map(row -> new OrderIssuesResponse.RequestGroup(
                                RequestReason.valueOf(row.getReason()),
                                row.getCause() == null ? null : ReplacementCause.valueOf(row.getCause()),
                                row.getTotal(), row.getOpen(),
                                row.getMedianHours() == null
                                        ? null : row.getMedianHours().setScale(1, RoundingMode.HALF_UP)))
                        .toList();
        return new OrderIssuesResponse(range.from(), range.to(),
                outcome.getCreated(), outcome.getCancelled(), outcome.getReturned(),
                Percentages.of(outcome.getCancelled() + outcome.getReturned(), outcome.getCreated()),
                scale(outcome.getReturnedShippingFee()), requests);
    }

    @Override
    @Transactional(readOnly = true)
    public CashFlowResponse getCashFlow(YearMonth from, YearMonth to) {
        YearMonth end = to != null ? to : YearMonth.now(VnDateRange.VN);
        YearMonth start = from != null ? from : end.minusMonths(DashboardThresholds.CASH_FLOW_RANGE_MONTHS - 1L);
        if (start.isAfter(end)) {
            throw new AppException(OrderErrorCode.INVALID_DATE_RANGE);
        }
        if (start.until(end, ChronoUnit.MONTHS) >= DashboardThresholds.CASH_FLOW_MAX_MONTHS) {
            ReportErrorCode code = ReportErrorCode.DATE_RANGE_TOO_LONG;
            throw new AppException(code, code.getMessage(),
                    Map.of("maxMonths", DashboardThresholds.CASH_FLOW_MAX_MONTHS));
        }
        VnDateRange range = new VnDateRange(start.atDay(1), end.atEndOfMonth());
        Map<String, CashFlowRow> byMonth = repository.findMonthlyCashFlow(range.startUtc(), range.endUtc()).stream()
                .collect(Collectors.toMap(CashFlowRow::getFlowMonth, Function.identity()));
        List<CashFlowResponse.SupplierDebt> debts = repository.findSupplierDebts().stream()
                .map(row -> new CashFlowResponse.SupplierDebt(
                        row.getSupplierId(), row.getName(), scale(row.getDebt()), row.getOldestReceiptDate()))
                .toList();
        return new CashFlowResponse(start, end,
                Stream.iterate(start, month -> !month.isAfter(end), month -> month.plusMonths(1))
                        .map(month -> toCashFlowMonth(month, byMonth.get(month.toString())))
                        .toList(),
                debts.stream().map(CashFlowResponse.SupplierDebt::debt).reduce(scale(BigDecimal.ZERO), BigDecimal::add),
                debts);
    }

    private static CashFlowResponse.Month toCashFlowMonth(YearMonth month, CashFlowRow row) {
        BigDecimal cashIn = scale(row == null ? BigDecimal.ZERO : row.getCashIn());
        BigDecimal expenses = scale(row == null ? BigDecimal.ZERO : row.getExpenses());
        BigDecimal supplierPayments = scale(row == null ? BigDecimal.ZERO : row.getSupplierPayments());
        return new CashFlowResponse.Month(month, cashIn, expenses, supplierPayments,
                cashIn.subtract(expenses).subtract(supplierPayments));
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
