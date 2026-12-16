package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.dto.response.InventoryHealthResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse.Item;
import com.manhnv.capstonebakerai.report.enums.BakerTodoKey;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;
import com.manhnv.capstonebakerai.report.enums.StaffWorkKey;
import com.manhnv.capstonebakerai.report.enums.WorkScope;
import com.manhnv.capstonebakerai.report.repository.BakerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.ManagerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardServicesTest {

    private static final UUID USER = UUID.randomUUID();

    @Test
    void workQueueReturnsEveryKeyWithItsOwnCount() {
        StaffDashboardRepository repository = mock(StaffDashboardRepository.class);
        var counts = mock(StaffDashboardRepository.WorkCounts.class);
        when(counts.getOrderConfirm()).thenReturn(1L);
        when(counts.getOrderShip()).thenReturn(2L);
        when(counts.getShipmentIssue()).thenReturn(3L);
        when(counts.getQuoteClaim()).thenReturn(4L);
        when(counts.getQuoteHandle()).thenReturn(5L);
        when(counts.getStocktakeCount()).thenReturn(6L);
        when(counts.getDisposalStart()).thenReturn(7L);
        when(counts.getDisposalFinish()).thenReturn(8L);
        when(counts.getStockInComplete()).thenReturn(0L);
        when(repository.countWork(USER)).thenReturn(counts);

        StaffWorkQueueResponse response = new StaffDashboardServiceImpl(repository).getWorkQueue(USER);

        assertEquals(List.of(
                new Item(StaffWorkKey.ORDER_CONFIRM, WorkScope.SHARED, 1),
                new Item(StaffWorkKey.ORDER_SHIP, WorkScope.SHARED, 2),
                new Item(StaffWorkKey.SHIPMENT_ISSUE, WorkScope.SHARED, 3),
                new Item(StaffWorkKey.QUOTE_CLAIM, WorkScope.SHARED, 4),
                new Item(StaffWorkKey.QUOTE_HANDLE, WorkScope.MINE, 5),
                new Item(StaffWorkKey.STOCKTAKE_COUNT, WorkScope.MINE, 6),
                new Item(StaffWorkKey.DISPOSAL_START, WorkScope.SHARED, 7),
                new Item(StaffWorkKey.DISPOSAL_FINISH, WorkScope.MINE, 8),
                new Item(StaffWorkKey.STOCK_IN_COMPLETE, WorkScope.SHARED, 0)
        ), response.items());
    }

    @Test
    void bakerTodoPassesTheScopeAndReturnsEveryKeyWithItsOwnCount() {
        BakerDashboardRepository repository = mock(BakerDashboardRepository.class);
        var counts = mock(BakerDashboardRepository.TodoCounts.class);
        when(counts.getUnansweredComment()).thenReturn(1L);
        when(counts.getIngredientApproval()).thenReturn(2L);
        when(counts.getToolApproval()).thenReturn(3L);
        when(counts.getUnitApproval()).thenReturn(4L);
        when(counts.getVegetarianTag()).thenReturn(5L);
        when(counts.getVideoFailed()).thenReturn(6L);
        when(counts.getStaleDraft()).thenReturn(7L);
        when(repository.countTodo(eq(USER), eq(true), any())).thenReturn(counts);
        when(repository.countTodo(eq(USER), eq(false), any())).thenReturn(counts);
        BakerDashboardService service = new BakerDashboardServiceImpl(repository);

        BakerTodoResponse response = service.getTodo(USER, DashboardScope.ALL);
        service.getTodo(USER, DashboardScope.MINE);

        assertEquals(List.of(BakerTodoKey.values()), response.items().stream().map(BakerTodoResponse.Item::key).toList());
        assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L),
                response.items().stream().map(BakerTodoResponse.Item::count).toList());
        verify(repository).countTodo(eq(USER), eq(true), any());
        verify(repository).countTodo(eq(USER), eq(false), any());
    }

    @Test
    void topProductsFilterByVietnameseDays() {
        ManagerDashboardRepository repository = mock(ManagerDashboardRepository.class);

        new ManagerDashboardServiceImpl(repository)
                .getTopProducts(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), 5);

        verify(repository).findTopProducts(
                LocalDateTime.of(2026, 11, 30, 17, 0), LocalDateTime.of(2026, 12, 1, 17, 0), 5);
    }

    @Test
    void slowItemShowsTheLastSaleAsAVietnameseDay() {
        ManagerDashboardRepository repository = mock(ManagerDashboardRepository.class);
        var totals = mock(ManagerDashboardRepository.InventoryTotals.class);
        when(totals.getStockValue()).thenReturn(new BigDecimal("100.555"));
        when(totals.getExpiredValue()).thenReturn(BigDecimal.ZERO);
        when(totals.getExpiringValue()).thenReturn(BigDecimal.ZERO);
        var sold = mock(ManagerDashboardRepository.SlowItemRow.class);
        when(sold.getQuantity()).thenReturn(BigDecimal.ONE);
        when(sold.getStockValue()).thenReturn(BigDecimal.TEN);
        when(sold.getLastSoldAt()).thenReturn(LocalDateTime.of(2026, 10, 1, 18, 0));
        var neverSold = mock(ManagerDashboardRepository.SlowItemRow.class);
        when(neverSold.getQuantity()).thenReturn(BigDecimal.ONE);
        when(neverSold.getStockValue()).thenReturn(BigDecimal.TEN);
        when(repository.findInventoryTotals(any(), any())).thenReturn(totals);
        when(repository.findSlowItems(any(), anyInt())).thenReturn(List.of(sold, neverSold));

        InventoryHealthResponse response = new ManagerDashboardServiceImpl(repository).getInventoryHealth();

        assertEquals(new BigDecimal("100.56"), response.stockValue());
        assertEquals(LocalDate.of(2026, 10, 2), response.slowItems().get(0).lastSoldAt());
        assertEquals(null, response.slowItems().get(1).lastSoldAt());
    }
}
