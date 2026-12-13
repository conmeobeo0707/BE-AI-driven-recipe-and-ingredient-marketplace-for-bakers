package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.CustomerActivityResponse;
import com.manhnv.capstonebakerai.report.dto.response.CustomerFunnelResponse;

import java.time.LocalDate;

public interface AdminCustomerDashboardService {
    CustomerFunnelResponse getFunnel(LocalDate from, LocalDate to);

    CustomerActivityResponse getActivity(LocalDate from, LocalDate to);
}
