package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.common.exception.AppException;
import com.manhnv.capstonebakerai.payment.repository.PaymentRepository;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import com.manhnv.capstonebakerai.warehouse.dto.SupplierPaymentCreateRequest;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.entity.Supplier;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import com.manhnv.capstonebakerai.warehouse.exception.WarehouseErrorCode;
import com.manhnv.capstonebakerai.warehouse.repository.StockInNoteRepository;
import com.manhnv.capstonebakerai.warehouse.repository.SupplierPaymentDetailRepository;
import com.manhnv.capstonebakerai.warehouse.repository.SupplierRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SupplierWarehouseErrorTest {
    @Test
    void rejectsDeleteWhenSupplierHasStockInNotes() {
        var suppliers = mock(SupplierRepository.class);
        var notes = mock(StockInNoteRepository.class);
        var service = new SupplierServiceImpl(suppliers, notes);
        UUID supplierId = UUID.randomUUID();
        var supplier = new Supplier();
        when(suppliers.findById(supplierId)).thenReturn(Optional.of(supplier));
        when(notes.existsBySupplierId(supplierId)).thenReturn(true);

        var error = assertThrows(AppException.class, () -> service.delete(supplierId));

        assertEquals(WarehouseErrorCode.SUPPLIER_IN_USE, error.getErrorCode());
        verify(suppliers, never()).delete(any());
    }

    @Test
    void rejectsPaymentAllocationExceedingRemainingDebt() {
        var suppliers = mock(SupplierRepository.class);
        var notes = mock(StockInNoteRepository.class);
        var payments = mock(PaymentRepository.class);
        var details = mock(SupplierPaymentDetailRepository.class);
        var service = new SupplierPaymentServiceImpl(suppliers, details, notes, payments,
                mock(UserSummaryService.class));
        UUID supplierId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        var note = new StockInNote();
        note.setNoteId(noteId);
        note.setCode("SIN-123");
        note.setDebtAmount(new BigDecimal("100.00"));
        when(suppliers.existsById(supplierId)).thenReturn(true);
        when(notes.lockBySupplierAndNoteIdsAndStatus(supplierId, Set.of(noteId), NoteStatus.COMPLETED))
                .thenReturn(List.of(note));

        var amount = new BigDecimal("101.00");
        var request = new SupplierPaymentCreateRequest(amount,
                List.of(new SupplierPaymentCreateRequest.Allocation(noteId, amount)));
        var error = assertThrows(AppException.class, () -> service.create(supplierId, request));

        assertEquals(WarehouseErrorCode.SUPPLIER_PAYMENT_EXCEEDS_DEBT, error.getErrorCode());
        assertEquals(Map.of("noteCode", "SIN-123", "remainingDebt", new BigDecimal("100.00")), error.getData());
        assertEquals(new BigDecimal("100.00"), note.getDebtAmount());
        verifyNoInteractions(payments, details);
    }
}
