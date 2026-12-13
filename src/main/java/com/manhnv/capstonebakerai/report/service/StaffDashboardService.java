package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.ExpirySummaryResponse;
import com.manhnv.capstonebakerai.report.dto.response.OrderFlowResponse;
import com.manhnv.capstonebakerai.report.dto.response.ProcessingTimeResponse;
import com.manhnv.capstonebakerai.report.dto.response.RestockListResponse;
import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;

import java.time.LocalDate;
import java.util.UUID;

public interface StaffDashboardService {
    StaffWorkQueueResponse getWorkQueue(UUID currentUserId);

    ExpirySummaryResponse getExpirySummary();

    RestockListResponse getRestockList(int limit);

    OrderFlowResponse getOrderFlow(LocalDate from, LocalDate to);

    ProcessingTimeResponse getProcessingTime(LocalDate from, LocalDate to);
}
