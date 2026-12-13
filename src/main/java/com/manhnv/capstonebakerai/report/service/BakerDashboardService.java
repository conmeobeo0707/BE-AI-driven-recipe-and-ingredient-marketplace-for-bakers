package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.BakerTodoResponse;
import com.manhnv.capstonebakerai.report.enums.DashboardScope;

import java.util.UUID;

public interface BakerDashboardService {
    BakerTodoResponse getTodo(UUID currentUserId, DashboardScope scope);
}
