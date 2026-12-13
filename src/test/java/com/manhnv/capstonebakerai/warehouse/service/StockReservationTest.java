package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.product.dtos.InventoryProduct;
import com.manhnv.capstonebakerai.product.dtos.InventoryUnit;
import com.manhnv.capstonebakerai.product.enums.ProductStatus;
import com.manhnv.capstonebakerai.product.service.ProductService;
import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.warehouse.dto.StockLine;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.entity.StockOutNote;
import com.manhnv.capstonebakerai.warehouse.entity.StockReservation;
import com.manhnv.capstonebakerai.warehouse.entity.StockReservationItem;
import com.manhnv.capstonebakerai.warehouse.enums.LotStatus;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.enums.StockOutType;
import com.manhnv.capstonebakerai.warehouse.enums.StockReservationStatus;
import com.manhnv.capstonebakerai.warehouse.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StockReservationTest {
    @Test
    void processSaleOrder_consumesReservedLotOnlyOnce() {
        var notes = mock(StockOutNoteRepository.class);
        var items = mock(StockOutItemRepository.class);
        var lots = mock(StockLotRepository.class);
        var support = mock(WarehouseSupport.class);
        var reservations = mock(StockReservationRepository.class);
        var reservationItems = mock(StockReservationItemRepository.class);
        var products = mock(ProductService.class);
        var service = new StockOutServiceImpl(notes, items, lots, support, products,
                mock(StockTransactionService.class), mock(StocktakeNoteRepository.class),
                mock(StocktakeItemRepository.class), mock(UserRepository.class), reservations, reservationItems);

        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        UUID lotId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        var quantity = new BigDecimal("1.00");
        var lot = new StockLot();
        lot.setLotId(lotId);
        lot.setProductId(productId);
        lot.setCurrentQuantity(quantity);
        lot.setStatus(LotStatus.STORAGE);
        lot.setUnitCost(BigDecimal.TEN);
        var reservation = new StockReservation();
        reservation.setReservationId(UUID.randomUUID());
        reservation.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        var allocation = new StockReservationItem();
        allocation.setReservation(reservation);
        allocation.setProductId(productId);
        allocation.setUnitId(unitId);
        allocation.setLotId(lotId);
        allocation.setQuantity(quantity);
        var unit = new InventoryUnit(unitId, productId, BigDecimal.ONE, true);

        when(reservations.lockByOrderId(orderId)).thenReturn(Optional.of(reservation));
        when(reservationItems.findByReservationReservationIdOrderByProductIdAscLotIdAsc(reservation.getReservationId()))
                .thenReturn(List.of(allocation));
        when(support.lockProducts(List.of(productId))).thenReturn(
                List.of(new InventoryProduct(productId, quantity, false, ProductStatus.ACTIVE)));
        when(support.unit(productId, unitId)).thenReturn(unit);
        when(support.baseUnit(productId)).thenReturn(unit);
        when(lots.findById(lotId)).thenReturn(Optional.of(lot));
        when(lots.lockByLotIds(List.of(lotId))).thenReturn(List.of(lot));
        when(notes.save(any(StockOutNote.class))).thenAnswer(invocation -> {
            StockOutNote note = invocation.getArgument(0);
            note.setNoteId(noteId);
            return note;
        });
        when(items.saveAll(anyList())).thenAnswer(invocation -> {
            when(items.findByNoteIdOrderByItemId(noteId)).thenReturn(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        when(reservationItems.sumHeldQuantity(eq(lotId), eq(StockReservationStatus.ACTIVE), any()))
                .thenAnswer(invocation -> reservation.getStatus() == StockReservationStatus.ACTIVE ? quantity : BigDecimal.ZERO);

        var lines = List.of(new StockLine(productId, unitId, 1));
        StockOutNote completed = service.processSaleOrder(orderId, lines);
        when(notes.lockByReferenceOrderIdAndType(orderId, StockOutType.SALE)).thenReturn(Optional.of(completed));
        assertSame(completed, service.processSaleOrder(orderId, lines));

        assertEquals(NoteStatus.COMPLETED, completed.getStatus());
        assertEquals(StockReservationStatus.CONSUMED, reservation.getStatus());
        assertEquals(0, lot.getCurrentQuantity().signum());
        verifyNoInteractions(products);
        verify(support).adjustStock(Map.of(productId, quantity.negate()));
    }

    @Test
    void prepareOrderReservation_reusesActiveDeadlineAndReallocatesExpiredHold() {
        var lots = mock(StockLotRepository.class);
        var support = mock(WarehouseSupport.class);
        var products = mock(ProductService.class);
        var reservations = mock(StockReservationRepository.class);
        var reservationItems = mock(StockReservationItemRepository.class);
        var service = new StockOutServiceImpl(mock(StockOutNoteRepository.class), mock(StockOutItemRepository.class),
                lots, support, products, mock(StockTransactionService.class), mock(StocktakeNoteRepository.class),
                mock(StocktakeItemRepository.class), mock(UserRepository.class), reservations, reservationItems);

        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        var lines = List.of(new StockLine(productId, unitId, 1));
        var reservation = new StockReservation();
        reservation.setReservationId(UUID.randomUUID());
        reservation.setOrderId(orderId);
        LocalDateTime firstDeadline = LocalDateTime.now().plusMinutes(1);
        reservation.setExpiresAt(firstDeadline);
        when(reservations.lockByOrderId(orderId)).thenReturn(Optional.of(reservation));

        assertEquals(firstDeadline, service.prepareOrderReservation(orderId, lines));
        verifyNoInteractions(reservationItems);

        reservation.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        var oldAllocation = new StockReservationItem();
        oldAllocation.setProductId(productId);
        when(reservationItems.findByReservationReservationIdOrderByProductIdAscLotIdAsc(reservation.getReservationId()))
                .thenReturn(List.of(oldAllocation));
        var unit = new InventoryUnit(unitId, productId, BigDecimal.ONE, true);
        when(products.getSaleRequirements(productId)).thenReturn(Map.of(productId, BigDecimal.ONE));
        when(products.getActiveInventoryUnit(productId, unitId)).thenReturn(unit);
        when(products.getActiveBaseInventoryUnit(productId)).thenReturn(unit);
        var lot = new StockLot();
        lot.setLotId(UUID.randomUUID());
        lot.setProductId(productId);
        lot.setCurrentQuantity(BigDecimal.ONE);
        when(lots.findSaleableLots(eq(productId), eq(LotStatus.STORAGE), any())).thenReturn(List.of(lot));

        LocalDateTime newDeadline = service.prepareOrderReservation(orderId, lines);

        assertTrue(newDeadline.isAfter(firstDeadline));
        assertEquals(newDeadline, reservation.getExpiresAt());
        assertEquals(StockReservationStatus.ACTIVE, reservation.getStatus());
        verify(reservationItems).deleteAll(List.of(oldAllocation));
        verify(reservationItems).saveAll(argThat(allocations -> {
            StockReservationItem allocation = allocations.iterator().next();
            return allocation.getReservation() == reservation && allocation.getLotId().equals(lot.getLotId());
        }));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void prepareOrderReservation_revalidatesDiscountedStockAfterExpiration(boolean hasEligibleLot) {
        var lots = mock(StockLotRepository.class);
        var products = mock(ProductService.class);
        var reservations = mock(StockReservationRepository.class);
        var reservationItems = mock(StockReservationItemRepository.class);
        var service = new StockOutServiceImpl(mock(StockOutNoteRepository.class), mock(StockOutItemRepository.class),
                lots, mock(WarehouseSupport.class), products, mock(StockTransactionService.class),
                mock(StocktakeNoteRepository.class), mock(StocktakeItemRepository.class), mock(UserRepository.class),
                reservations, reservationItems);

        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        LocalDate cutoff = LocalDate.now().plusDays(7);
        var reservation = new StockReservation();
        reservation.setReservationId(UUID.randomUUID());
        reservation.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        when(reservations.lockByOrderId(orderId)).thenReturn(Optional.of(reservation));
        var unit = new InventoryUnit(unitId, productId, BigDecimal.ONE, true);
        when(products.getSaleRequirements(productId)).thenReturn(Map.of(productId, BigDecimal.ONE));
        when(products.getActiveInventoryUnit(productId, unitId)).thenReturn(unit);
        when(products.getActiveBaseInventoryUnit(productId)).thenReturn(unit);
        var lot = new StockLot();
        lot.setLotId(UUID.randomUUID());
        lot.setProductId(productId);
        lot.setCurrentQuantity(BigDecimal.TEN);
        lot.setExpiryDate(hasEligibleLot ? cutoff : cutoff.plusDays(1));
        when(lots.findSaleableLots(eq(productId), eq(LotStatus.STORAGE), any())).thenReturn(List.of(lot));

        var lines = List.of(new StockLine(productId, unitId, 2, BigDecimal.ONE, cutoff));
        if (hasEligibleLot) {
            assertDoesNotThrow(() -> service.prepareOrderReservation(orderId, lines));
            verify(reservationItems).saveAll(anyList());
        } else {
            assertThrows(AppException.class, () -> service.prepareOrderReservation(orderId, lines));
            verify(reservationItems, never()).saveAll(anyList());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void activeReservationProtectsLastUnitAndReleaseLeavesPhysicalStockUnchanged(boolean useFractionalCombo) {
        var lots = mock(StockLotRepository.class);
        var support = mock(WarehouseSupport.class);
        var products = mock(ProductService.class);
        var reservations = mock(StockReservationRepository.class);
        var reservationItems = mock(StockReservationItemRepository.class);
        var stockOut = new StockOutServiceImpl(mock(StockOutNoteRepository.class), mock(StockOutItemRepository.class),
                lots, support, products, mock(StockTransactionService.class), mock(StocktakeNoteRepository.class),
                mock(StocktakeItemRepository.class), mock(UserRepository.class), reservations, reservationItems);

        UUID firstOrder = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        var quantity = new BigDecimal("1.00");
        var expiresAt = LocalDateTime.now().plusMinutes(15);
        var lot = new StockLot();
        lot.setLotId(UUID.randomUUID());
        lot.setProductId(productId);
        lot.setCurrentQuantity(quantity);
        UUID orderProductId = useFractionalCombo ? UUID.randomUUID() : productId;
        var orderLines = List.of(new StockLine(orderProductId, unitId, useFractionalCombo ? 3 : 1));
        var unit = new InventoryUnit(unitId, productId, BigDecimal.ONE, true);
        when(products.getSaleRequirements(orderProductId)).thenReturn(Map.of(productId,
                useFractionalCombo ? new BigDecimal("0.331") : BigDecimal.ONE));
        when(products.getActiveInventoryUnit(orderProductId, unitId)).thenReturn(unit);
        when(products.getActiveBaseInventoryUnit(productId)).thenReturn(unit);
        when(lots.findSaleableLots(productId, LotStatus.STORAGE, expiresAt.toLocalDate())).thenReturn(List.of(lot));

        when(reservationItems.saveAll(anyList())).thenAnswer(invocation -> {
            List<StockReservationItem> allocations = invocation.getArgument(0);
            StockReservationItem allocation = allocations.getFirst();
            assertEquals(firstOrder, allocation.getReservation().getOrderId());
            assertEquals(lot.getLotId(), allocation.getLotId());
            assertEquals(quantity, allocation.getQuantity());
            allocation.getReservation().setReservationId(UUID.randomUUID());
            when(reservations.lockByOrderId(firstOrder)).thenReturn(Optional.of(allocation.getReservation()));
            when(reservationItems.findByReservationReservationIdOrderByProductIdAscLotIdAsc(
                    allocation.getReservation().getReservationId())).thenReturn(allocations);
            when(reservationItems.sumHeldQuantity(eq(lot.getLotId()), eq(StockReservationStatus.ACTIVE), any()))
                    .thenReturn(quantity);
            return allocations;
        });

        stockOut.reserveForOrder(firstOrder, orderLines, expiresAt);
        assertThrows(AppException.class, () -> stockOut.reserveForOrder(UUID.randomUUID(), orderLines, expiresAt));
        stockOut.releaseOrderReservation(firstOrder);

        StockReservation reservation = reservations.lockByOrderId(firstOrder).orElseThrow();
        assertEquals(StockReservationStatus.RELEASED, reservation.getStatus());
        assertEquals(quantity, lot.getCurrentQuantity());
        verify(reservationItems, times(1)).saveAll(anyList());
        verify(support).refreshProductStatuses(java.util.Set.of(productId));
        verify(support).refreshProductStatuses(List.of(productId));
    }
}
