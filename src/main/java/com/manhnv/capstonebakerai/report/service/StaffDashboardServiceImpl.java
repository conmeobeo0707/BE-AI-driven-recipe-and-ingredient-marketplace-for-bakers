package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.ExpirySummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.ExpirySummaryResponse.Bucket;
import com.manhnv.capstonebakerai.report.dto.response.OrderFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.ProcessingTimeResponse;
import com.manhnv.capstonebakerai.report.dto.response.RestockListResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse.Item;
import com.manhnv.capstonebakerai.report.enums.OrderStep;
import com.manhnv.capstonebakerai.report.enums.StaffWorkKey;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository.DailyFlow;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository.ExpiryCounts;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository.RestockRow;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository.StepTime;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository.WorkCounts;
import com.manhnv.capstonebakerai.report.support.VnDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StaffDashboardServiceImpl implements StaffDashboardService {

    private final StaffDashboardRepository repository;

    @Override
    @Transactional(readOnly = true)
    public StaffWorkQueueResponse getWorkQueue(UUID currentUserId) {
        WorkCounts counts = repository.countWork(currentUserId);
        return new StaffWorkQueueResponse(Arrays.stream(StaffWorkKey.values())
                .map(key -> new Item(key, key.getScope(), countOf(key, counts)))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ExpirySummaryResponse getExpirySummary() {
        int urgent = DashboardThresholds.EXPIRY_URGENT_DAYS;
        int soon = DashboardThresholds.EXPIRY_SOON_DAYS;
        int watch = DashboardThresholds.EXPIRY_WATCH_DAYS;
        LocalDate today = LocalDate.now(VnDateRange.VN);
        ExpiryCounts counts = repository.countLotsByExpiry(
                today, today.plusDays(urgent), today.plusDays(soon), today.plusDays(watch));
        return new ExpirySummaryResponse(
                counts.getExpiredWithoutDisposal(),
                counts.getExpiredPendingDisposal(),
                List.of(new Bucket(0, urgent, counts.getUrgent()),
                        new Bucket(urgent + 1, soon, counts.getSoon()),
                        new Bucket(soon + 1, watch, counts.getWatch())));
    }

    @Override
    @Transactional(readOnly = true)
    public RestockListResponse getRestockList(int limit) {
        int windowDays = DashboardThresholds.DAILY_SALES_WINDOW_DAYS;
        return new RestockListResponse(repository.findProductsToRestock(
                        LocalDateTime.now(ZoneOffset.UTC).minusDays(windowDays),
                        windowDays, DashboardThresholds.RESTOCK_DAYS_LEFT, limit).stream()
                .map(row -> toRestockItem(row, BigDecimal.valueOf(windowDays)))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public OrderFlowResponse getOrderFlow(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.ofSeries(from, to, DashboardThresholds.ORDER_FLOW_RANGE_DAYS);
        Map<LocalDate, DailyFlow> byDay = repository.findDailyFlow(range.startUtc(), range.endUtc()).stream()
                .collect(Collectors.toMap(DailyFlow::getFlowDate, Function.identity()));
        return new OrderFlowResponse(range.from(), range.to(), range.days()
                .map(day -> {
                    DailyFlow flow = byDay.get(day);
                    return flow == null
                            ? new OrderFlowResponse.Point(day, 0, 0)
                            : new OrderFlowResponse.Point(day, flow.getIncoming(), flow.getConfirmed());
                })
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ProcessingTimeResponse getProcessingTime(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.of(from, to);
        Map<String, StepTime> byStep = repository.findStepTimes(range.startUtc(), range.endUtc()).stream()
                .collect(Collectors.toMap(StepTime::getStepKey, Function.identity()));
        return new ProcessingTimeResponse(range.from(), range.to(), Arrays.stream(OrderStep.values())
                .map(step -> {
                    StepTime time = byStep.get(step.name());
                    return time == null
                            ? new ProcessingTimeResponse.Step(step, null, 0)
                            : new ProcessingTimeResponse.Step(step,
                                    time.getMedianMinutes().setScale(0, RoundingMode.HALF_UP).longValue(),
                                    time.getOrderCount());
                })
                .toList());
    }

    private static RestockListResponse.Item toRestockItem(RestockRow row, BigDecimal windowDays) {
        BigDecimal sold = row.getSoldQuantity();
        // Divided once from the unrounded sales, so the rounding of dailySales does not distort it.
        BigDecimal daysLeft = sold.signum() == 0
                ? null
                : row.getStock().multiply(windowDays).divide(sold, 1, RoundingMode.HALF_UP);
        return new RestockListResponse.Item(
                row.getProductId(), row.getName(), row.getUnitName(), row.getStock(), row.getMinStock(),
                sold.divide(windowDays, 2, RoundingMode.HALF_UP), daysLeft);
    }

    private static long countOf(StaffWorkKey key, WorkCounts counts) {
        return switch (key) {
            case ORDER_CONFIRM -> counts.getOrderConfirm();
            case ORDER_SHIP -> counts.getOrderShip();
            case SHIPMENT_ISSUE -> counts.getShipmentIssue();
            case QUOTE_CLAIM -> counts.getQuoteClaim();
            case QUOTE_HANDLE -> counts.getQuoteHandle();
            case STOCKTAKE_COUNT -> counts.getStocktakeCount();
            case DISPOSAL_START -> counts.getDisposalStart();
            case DISPOSAL_FINISH -> counts.getDisposalFinish();
            case STOCK_IN_COMPLETE -> counts.getStockInComplete();
        };
    }
}
