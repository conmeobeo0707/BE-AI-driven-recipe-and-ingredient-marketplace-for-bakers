package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.order.enums.ReplacementCause;
import com.manhnv.capstonebakerai.recommendation.knowledge.repository.RecommendationModelRepository;
import com.manhnv.capstonebakerai.report.constant.DashboardThresholds;
import com.manhnv.capstonebakerai.report.dto.response.CashFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.OrderFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.OrderIssuesResponse;
import com.manhnv.capstonebakerai.report.dto.response.ProcessingTimeResponse;
import com.manhnv.capstonebakerai.report.enums.OrderStep;
import com.manhnv.capstonebakerai.report.repository.AdminAiDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository;
import com.manhnv.capstonebakerai.support.enums.RequestReason;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TimeBasedDashboardServicesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    private final ManagerDashboardRepository managerRepository = mock(ManagerDashboardRepository.class);
    private final ManagerDashboardService manager = new ManagerDashboardServiceImpl(managerRepository);
    private final StaffDashboardRepository staffRepository = mock(StaffDashboardRepository.class);
    private final StaffDashboardService staff = new StaffDashboardServiceImpl(staffRepository);

    @Test
    void conversionIgnoresUsesThatStillHaveTimeLeft() {
        var repository = mock(AdminAiDashboardRepository.class);
        var counts = mock(AdminAiDashboardRepository.ConversionCounts.class);
        when(counts.getAiCustomers()).thenReturn(8L);
        when(counts.getPurchasedCustomers()).thenReturn(2L);
        when(repository.countConversion(any(), any(), anyLong())).thenReturn(counts);
        var service = new AdminAiDashboardServiceImpl(repository, mock(RecommendationModelRepository.class));
        LocalDate old = LocalDate.of(2025, 1, 1);

        var recent = service.getConversion(null, null);
        service.getConversion(old, old);

        assertEquals(new BigDecimal("25.0"), recent.conversionRate());
        assertEquals(7, recent.windowDays());
        ArgumentCaptor<Instant> end = ArgumentCaptor.forClass(Instant.class);
        verify(repository, times(2)).countConversion(any(), end.capture(), eq(7L));
        assertFalse(end.getAllValues().get(0)
                .isAfter(Instant.now().minus(DashboardThresholds.AI_CONVERSION_WINDOW)));
        assertEquals(Instant.parse("2025-01-01T17:00:00Z"), end.getAllValues().get(1));
    }

    @Test
    void orderFlowFillsMissingDaysAndDefaultsToTwoWeeks() {
        var row = mock(StaffDashboardRepository.DailyFlow.class);
        when(row.getFlowDate()).thenReturn(DAY);
        when(row.getIncoming()).thenReturn(3L);
        when(row.getConfirmed()).thenReturn(1L);
        when(staffRepository.findDailyFlow(any(), any())).thenReturn(List.of(row));

        assertEquals(List.of(new OrderFlowResponse.Point(DAY, 3, 1), new OrderFlowResponse.Point(DAY.plusDays(1), 0, 0)),
                staff.getOrderFlow(DAY, DAY.plusDays(1)).points());
        assertEquals(DashboardThresholds.ORDER_FLOW_RANGE_DAYS, staff.getOrderFlow(null, null).points().size());
    }

    @Test
    void processingTimeKeepsStepsWithoutOrders() {
        var row = mock(StaffDashboardRepository.StepTime.class);
        when(row.getStepKey()).thenReturn("PREPARE");
        when(row.getOrderCount()).thenReturn(4L);
        when(row.getMedianMinutes()).thenReturn(new BigDecimal("89.5"));
        when(staffRepository.findStepTimes(any(), any())).thenReturn(List.of(row));

        assertEquals(List.of(
                new ProcessingTimeResponse.Step(OrderStep.CONFIRM, null, 0),
                new ProcessingTimeResponse.Step(OrderStep.PREPARE, 90L, 4),
                new ProcessingTimeResponse.Step(OrderStep.DELIVERY, null, 0)), staff.getProcessingTime(DAY, DAY).steps());
    }

    @Test
    void orderIssuesCountCancelledAndReturnedAsFailures() {
        var outcome = mock(ManagerDashboardRepository.OrderOutcome.class);
        when(outcome.getCreated()).thenReturn(40L);
        when(outcome.getCancelled()).thenReturn(3L);
        when(outcome.getReturned()).thenReturn(1L);
        when(outcome.getReturnedShippingFee()).thenReturn(new BigDecimal("35000"));
        var lost = mock(ManagerDashboardRepository.RequestRow.class);
        when(lost.getReason()).thenReturn("MISSING_ITEM");
        when(lost.getCause()).thenReturn("LOST");
        when(lost.getTotal()).thenReturn(2L);
        when(lost.getMedianHours()).thenReturn(new BigDecimal("6.04"));
        var late = mock(ManagerDashboardRepository.RequestRow.class);
        when(late.getReason()).thenReturn("LATE_DELIVERY");
        when(late.getTotal()).thenReturn(1L);
        when(late.getOpen()).thenReturn(1L);
        when(managerRepository.findOrderOutcome(any(), any())).thenReturn(outcome);
        when(managerRepository.findSupportRequests(any(), any())).thenReturn(List.of(lost, late));

        OrderIssuesResponse response = manager.getOrderIssues(DAY, DAY);

        assertEquals(new BigDecimal("10.0"), response.failureRate());
        assertEquals(List.of(
                new OrderIssuesResponse.RequestGroup(
                        RequestReason.MISSING_ITEM, ReplacementCause.LOST, 2, 0, new BigDecimal("6.0")),
                new OrderIssuesResponse.RequestGroup(RequestReason.LATE_DELIVERY, null, 1, 1, null)), response.requests());
    }

    @Test
    void cashFlowSubtractsBothKindsOfSpendingAndFillsMissingMonths() {
        var row = mock(ManagerDashboardRepository.CashFlowRow.class);
        when(row.getFlowMonth()).thenReturn("2026-11");
        when(row.getCashIn()).thenReturn(new BigDecimal("1000"));
        when(row.getExpenses()).thenReturn(new BigDecimal("300"));
        when(row.getSupplierPayments()).thenReturn(new BigDecimal("900"));
        var debt = mock(ManagerDashboardRepository.SupplierDebtRow.class);
        when(debt.getDebt()).thenReturn(new BigDecimal("70"));
        when(managerRepository.findMonthlyCashFlow(any(), any())).thenReturn(List.of(row));
        when(managerRepository.findSupplierDebts()).thenReturn(List.of(debt, debt));

        CashFlowResponse response = manager.getCashFlow(YearMonth.of(2026, 11), YearMonth.of(2026, 12));

        assertEquals(List.of(YearMonth.of(2026, 11), YearMonth.of(2026, 12)),
                response.months().stream().map(CashFlowResponse.Month::month).toList());
        assertEquals(new BigDecimal("-200.00"), response.months().get(0).net());
        assertEquals(new BigDecimal("0.00"), response.months().get(1).net());
        assertEquals(new BigDecimal("140.00"), response.totalSupplierDebt());
        verify(managerRepository).findMonthlyCashFlow(
                LocalDateTime.of(2026, 10, 31, 17, 0), LocalDateTime.of(2026, 12, 31, 17, 0));
    }

    @Test
    void cashFlowRejectsInvalidMonthRanges() {
        YearMonth end = YearMonth.of(2026, 12);
        YearMonth longest = end.minusMonths(DashboardThresholds.CASH_FLOW_MAX_MONTHS - 1L);

        assertEquals(DashboardThresholds.CASH_FLOW_MAX_MONTHS, manager.getCashFlow(longest, end).months().size());
        assertThrows(AppException.class, () -> manager.getCashFlow(longest.minusMonths(1), end));
        assertThrows(AppException.class, () -> manager.getCashFlow(end.plusMonths(1), end));
    }
}
