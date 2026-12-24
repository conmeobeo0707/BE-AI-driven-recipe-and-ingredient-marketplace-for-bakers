package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.user.repository.UserRepository;
import com.manhnv.capstonebakerai.warehouse.dto.StockTransactionFilter;
import com.manhnv.capstonebakerai.warehouse.dto.StockTransactionResponse;
import com.manhnv.capstonebakerai.warehouse.entity.StockLot;
import com.manhnv.capstonebakerai.warehouse.entity.StockTransaction;
import com.manhnv.capstonebakerai.warehouse.enums.StockTransactionRefType;
import com.manhnv.capstonebakerai.warehouse.enums.StockTransactionType;
import com.manhnv.capstonebakerai.warehouse.repository.StockInNoteRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockLotRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockOutNoteRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StockTransactionRepository;
import com.manhnv.capstonebakerai.warehouse.repository.StocktakeNoteRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class StockTransactionSearchTest {
    private static final StockTransactionFilter NO_FILTER =
            new StockTransactionFilter(null, null, null, null, null, null, null, null);

    private final StockTransactionRepository transactions = mock(StockTransactionRepository.class);
    private final StockLotRepository stockLots = mock(StockLotRepository.class);
    private final StockTransactionServiceImpl service = new StockTransactionServiceImpl(transactions,
            mock(StockInNoteRepository.class), mock(StockOutNoteRepository.class),
            mock(StocktakeNoteRepository.class), mock(UserRepository.class), stockLots);

    @Test
    void searchFillsProductNameAndLotCodeWithOneQueryEachAndNullWhenRowIsGone() {
        UUID flourId = UUID.randomUUID();
        UUID deletedProductId = UUID.randomUUID();
        UUID flourLotId = UUID.randomUUID();
        UUID deletedLotId = UUID.randomUUID();
        Pageable pageable = PageRequest.of(0, 20);
        List<StockTransaction> rows = List.of(
                transaction(flourLotId, flourId),
                transaction(flourLotId, flourId),
                transaction(deletedLotId, deletedProductId));
        when(transactions.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(rows, pageable, rows.size()));
        when(stockLots.findProductNames(any())).thenReturn(List.of(productName(flourId, "Bột mì số 8")));
        StockLot flourLot = new StockLot();
        flourLot.setLotId(flourLotId);
        flourLot.setLotCode("LOT-20261220-0001");
        when(stockLots.findAllById(any())).thenReturn(List.of(flourLot));

        Page<StockTransactionResponse> page = service.search(NO_FILTER, pageable);

        assertEquals(3, page.getTotalElements());
        StockTransactionResponse known = page.getContent().get(0);
        assertEquals("Bột mì số 8", known.productName());
        assertEquals("LOT-20261220-0001", known.lotCode());
        assertEquals(flourId, known.productId());
        assertEquals(flourLotId, known.stockLotId());
        assertEquals("Bột mì số 8", page.getContent().get(1).productName());
        StockTransactionResponse gone = page.getContent().get(2);
        assertNull(gone.productName());
        assertNull(gone.lotCode());
        assertEquals(deletedProductId, gone.productId());
        assertEquals(deletedLotId, gone.stockLotId());

        verify(stockLots, times(1)).findProductNames(argThat(ids -> sameIds(ids, flourId, deletedProductId)));
        verify(stockLots, times(1)).findAllById(argThat(ids -> sameIds(ids, flourLotId, deletedLotId)));
    }

    @Test
    void emptyPageDoesNotQueryProductsOrLots() {
        Pageable pageable = PageRequest.of(0, 20);
        when(transactions.findAll(any(Specification.class), eq(pageable))).thenReturn(Page.empty(pageable));

        assertEquals(0, service.search(NO_FILTER, pageable).getTotalElements());

        verifyNoInteractions(stockLots);
    }

    private static StockTransaction transaction(UUID lotId, UUID productId) {
        StockTransaction transaction = new StockTransaction();
        transaction.setId(UUID.randomUUID());
        transaction.setStockLotId(lotId);
        transaction.setProductId(productId);
        transaction.setTransactionType(StockTransactionType.STOCK_IN);
        transaction.setQuantityChange(BigDecimal.TEN);
        transaction.setBalanceAfter(BigDecimal.TEN);
        transaction.setRefType(StockTransactionRefType.STOCK_IN_NOTE);
        transaction.setRefId(UUID.randomUUID());
        return transaction;
    }

    private static StockLotRepository.ProductNameView productName(UUID productId, String name) {
        return new StockLotRepository.ProductNameView() {
            @Override public UUID getProductId() { return productId; }
            @Override public String getName() { return name; }
        };
    }

    private static boolean sameIds(Iterable<UUID> ids, UUID... expected) {
        List<UUID> actual = ids instanceof Collection<UUID> collection ? List.copyOf(collection) : List.of();
        return actual.size() == expected.length && Set.copyOf(actual).equals(Set.of(expected));
    }
}
