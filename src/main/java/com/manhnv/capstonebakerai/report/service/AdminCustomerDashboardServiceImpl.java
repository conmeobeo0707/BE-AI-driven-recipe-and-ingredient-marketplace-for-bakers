package com.manhnv.capstonebakerai.report.service;

import com.manhnv.capstonebakerai.report.dto.response.CustomerActivityResponse;
import com.manhnv.capstonebakerai.report.dto.response.CustomerFunnelResponse;
import com.manhnv.capstonebakerai.report.dto.response.CustomerFunnelResponse.Step;
import com.manhnv.capstonebakerai.report.enums.CustomerFunnelStep;
import com.manhnv.capstonebakerai.report.repository.AdminCustomerDashboardRepository;
import com.manhnv.capstonebakerai.report.repository.AdminCustomerDashboardRepository.DailyActive;
import com.manhnv.capstonebakerai.report.repository.AdminCustomerDashboardRepository.DailyRegistrations;
import com.manhnv.capstonebakerai.report.repository.AdminCustomerDashboardRepository.FunnelCounts;
import com.manhnv.capstonebakerai.report.support.VnDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminCustomerDashboardServiceImpl implements AdminCustomerDashboardService {

    private final AdminCustomerDashboardRepository repository;

    @Override
    @Transactional(readOnly = true)
    public CustomerFunnelResponse getFunnel(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.of(from, to);
        FunnelCounts counts = repository.countFunnel(range.startUtc(), range.endUtc());
        return new CustomerFunnelResponse(range.from(), range.to(), List.of(
                new Step(CustomerFunnelStep.REGISTERED, counts.getRegistered()),
                new Step(CustomerFunnelStep.VERIFIED, counts.getVerified()),
                new Step(CustomerFunnelStep.ENGAGED, counts.getEngaged()),
                new Step(CustomerFunnelStep.PURCHASED, counts.getPurchased()),
                new Step(CustomerFunnelStep.REPURCHASED, counts.getRepurchased())
        ));
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerActivityResponse getActivity(LocalDate from, LocalDate to) {
        VnDateRange range = VnDateRange.ofSeries(from, to);
        List<DailyRegistrations> registrations =
                repository.findDailyRegistrations(range.startUtc(), range.endUtc());
        Map<LocalDate, Long> newByDay = registrations.stream()
                .collect(Collectors.toMap(DailyRegistrations::getRegisteredDate, DailyRegistrations::getTotal));
        Map<LocalDate, Long> activeByDay = repository.findDailyActive(
                        range.startInstant(), range.endInstant(), range.startUtc(), range.endUtc()).stream()
                .collect(Collectors.toMap(DailyActive::getActiveDate, DailyActive::getCustomers));
        long active = repository.countActive(
                range.startInstant(), range.endInstant(), range.startUtc(), range.endUtc());
        return new CustomerActivityResponse(range.from(), range.to(),
                new CustomerActivityResponse.Totals(
                        registrations.stream().mapToLong(DailyRegistrations::getTotal).sum(),
                        registrations.stream().mapToLong(DailyRegistrations::getVerified).sum(),
                        active),
                range.days()
                        .map(day -> new CustomerActivityResponse.Point(
                                day, newByDay.getOrDefault(day, 0L), activeByDay.getOrDefault(day, 0L)))
                        .toList());
    }
}
