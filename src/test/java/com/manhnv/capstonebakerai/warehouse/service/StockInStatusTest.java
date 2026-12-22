package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.warehouse.exception.WarehouseErrorCode;
import com.manhnv.capstonebakerai.warehouse.entity.StockInItem;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.repository.StockInItemRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockInNoteRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.repository.SupplierRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class StockInStatusTest {
    @Test
    void completingReceiptValidatesStatusAndExpiryDateBeforeUpdatingStock() {
        var notes = mock(StockInNoteRepository.class);
        var items = mock(StockInItemRepository.class);
        var lots = mock(StockLotRepository.class);
        var support = mock(WarehouseSupport.class);
        var service = new StockInServiceImpl(notes, items, lots, mock(SupplierRepository.class), support,
                mock(StockTransactionService.class));

        UUID noteId = UUID.randomUUID();
        var note = new StockInNote();
        note.setNoteId(noteId);
        note.setStatus(NoteStatus.COMPLETED);
        var item = new StockInItem();
        when(notes.lockById(noteId)).thenReturn(Optional.of(note));
        when(items.findByNoteIdOrderByItemId(noteId)).thenReturn(List.of(item));

        var statusError = assertThrows(AppException.class, () -> service.complete(noteId));
        assertEquals(WarehouseErrorCode.STOCK_IN_NOT_PENDING, statusError.getErrorCode());
        assertEquals(Map.of("currentStatus", NoteStatus.COMPLETED), statusError.getData());

        note.setStatus(NoteStatus.PENDING);
        assertEquals(WarehouseErrorCode.STOCK_IN_EXPIRY_DATE_REQUIRED,
                assertThrows(AppException.class, () -> service.complete(noteId)).getErrorCode());
        item.setExpiryDate(LocalDate.now().minusDays(1));
        assertEquals(WarehouseErrorCode.STOCK_IN_EXPIRY_DATE_PAST,
                assertThrows(AppException.class, () -> service.complete(noteId)).getErrorCode());

        verifyNoInteractions(lots, support);
        verify(notes, never()).save(any());
        assertEquals(NoteStatus.PENDING, note.getStatus());
    }

    @Test
    void completingReceiptRefreshesProductStatusAfterRecordingStock() {
        var notes = mock(StockInNoteRepository.class);
        var items = mock(StockInItemRepository.class);
        var lots = mock(StockLotRepository.class);
        var support = mock(WarehouseSupport.class);
        var service = new StockInServiceImpl(notes, items, lots, mock(SupplierRepository.class), support,
                mock(StockTransactionService.class));

        UUID noteId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        var note = new StockInNote();
        note.setNoteId(noteId);
        var item = new StockInItem();
        item.setProductId(productId);
        item.setQuantity(BigDecimal.ONE);
        item.setConversionFactor(BigDecimal.ONE);
        item.setUnitPrice(BigDecimal.TEN);
        item.setExpiryDate(LocalDate.now().plusDays(1));
        when(notes.lockById(noteId)).thenReturn(Optional.of(note));
        when(items.findByNoteIdOrderByItemId(noteId)).thenReturn(List.of(item));
        when(lots.save(any(StockLot.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(notes.save(note)).thenReturn(note);

        assertEquals(NoteStatus.COMPLETED, service.complete(noteId).getStatus());

        var writes = inOrder(lots, support);
        writes.verify(lots).save(any(StockLot.class));
        writes.verify(support).adjustStock(Map.of(productId, new BigDecimal("1.00")));
        writes.verify(support).refreshProductStatuses(List.of(productId));
    }
}
