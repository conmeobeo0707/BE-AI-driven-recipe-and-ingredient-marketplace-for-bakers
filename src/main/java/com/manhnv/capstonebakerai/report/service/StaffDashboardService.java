package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.StaffWorkQueueResponse;

import java.util.UUID;

public interface StaffDashboardService {
    StaffWorkQueueResponse getWorkQueue(UUID currentUserId);
}
