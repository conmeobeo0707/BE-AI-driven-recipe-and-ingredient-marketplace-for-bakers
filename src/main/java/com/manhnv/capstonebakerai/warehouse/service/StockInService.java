package com.manhnv.capstonebakerai.warehouse.service;

import com.manhnv.capstonebakerai.warehouse.dto.StockInCreateRequest;
import com.manhnv.capstonebakerai.warehouse.dto.StockInDetailResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StockInStatusSummaryResponse;
import com.manhnv.capstonebakerai.warehouse.dto.StockInUpdateRequest;
import com.manhnv.capstonebakerai.warehouse.entity.StockInNote;
import com.manhnv.capstonebakerai.warehouse.enums.NoteStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.UUID;

public interface StockInService {
    Page<StockInNote> list(NoteStatus status, Pageable pageable);
    Page<StockInNote> list(NoteStatus status, String keyword, Pageable pageable);
    StockInDetailResponse get(UUID noteId);
    StockInNote create(StockInCreateRequest request);
    StockInDetailResponse update(UUID noteId, StockInUpdateRequest request);
    StockInNote complete(UUID noteId);
    StockInNote cancel(UUID noteId);
    StockInStatusSummaryResponse getStatusSummary();
}
