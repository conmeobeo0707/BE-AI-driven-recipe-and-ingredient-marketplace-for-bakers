package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse.Item;
import com.manhnv.capstonebakerai.report.enums.StaffWorkKey;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.StaffDashboardRepository.WorkCounts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.UUID;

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
