package com.manhnv.capstonebakerai.common.helper;

import com.manhnv.capstonebakerai.product.dtos.CategoryResponse;
import com.manhnv.capstonebakerai.warehouse.controller.StockTransactionController;
import com.manhnv.capstonebakerai.warehouse.dto.StockTransactionFilter;
import com.manhnv.capstonebakerai.warehouse.service.StockTransactionService;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.entity.StockOutNote;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class VnTimeTest {
    @Test
    void convertsUtcAcrossVietnamMidnightAndBack() {
        var beforeMidnight = LocalDateTime.of(2026, 12, 23, 16, 59, 59);
        var midnight = beforeMidnight.plusSeconds(1);
        assertEquals(LocalDate.of(2026, 12, 23), VnTime.toVnDate(beforeMidnight));
        assertEquals(LocalDate.of(2026, 12, 24), VnTime.toVnDate(midnight));
        assertEquals(LocalDateTime.of(2026, 12, 24, 0, 0), VnTime.toVn(midnight));
        assertEquals(midnight, VnTime.toUtc(VnTime.toVn(midnight)));
        assertEquals(midnight, VnTime.startOfDayUtc(LocalDate.of(2026, 12, 24)));
        assertNull(VnTime.toVn(null));
    }

    @Test
    void stockTransactionFilterConvertsVietnamInputToUtcQueryBounds() {
        var service = mock(StockTransactionService.class);
        var controller = new StockTransactionController(service);
        var page = PageRequest.of(0, 20);
        var from = LocalDateTime.of(2026, 12, 24, 0, 0);
        var to = LocalDateTime.of(2026, 12, 24, 23, 59);
        controller.list(null, null, null, null, null, null, from, to, page);
        verify(service).search(new StockTransactionFilter(null, null, null, null, null, null,
                LocalDateTime.of(2026, 12, 23, 17, 0), LocalDateTime.of(2026, 12, 24, 16, 59)), page);
    }

    @Test
    void serializesUtcEntityAndDtoTimestampsInVietnamWithoutChangingStoredValues() {
        var mapper = JsonMapper.builder().build();
        var utc = LocalDateTime.of(2026, 12, 23, 18, 15);
        var local = LocalDateTime.of(2026, 12, 24, 1, 15);
        var receipt = new StockInNote();
        receipt.setReceiptDate(local);
        receipt.setCreatedAt(utc);
        receipt.setUpdatedAt(utc);
        var receiptJson = mapper.readTree(mapper.writeValueAsString(receipt));
        assertEquals(local, LocalDateTime.parse(receiptJson.get("receiptDate").asText()));
        assertEquals(local, LocalDateTime.parse(receiptJson.get("createdAt").asText()));
        assertEquals(utc, receipt.getCreatedAt());

        var disposal = new StockOutNote();
        disposal.setApprovedAt(utc);
        var disposalJson = mapper.readTree(mapper.writeValueAsString(disposal));
        assertEquals(local, LocalDateTime.parse(disposalJson.get("approvedAt").asText()));

        var category = new CategoryResponse(UUID.randomUUID(), "Sugar", utc);
        var categoryJson = mapper.readTree(mapper.writeValueAsString(category));
        assertEquals(local, LocalDateTime.parse(categoryJson.get("createdAt").asText()));
        assertEquals(utc, category.createdAt());
    }
}
