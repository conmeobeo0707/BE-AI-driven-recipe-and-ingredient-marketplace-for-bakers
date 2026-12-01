package com.manhnv.capstonebakerai.report.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AdminDashboardSummaryResponse(
        Customers customers,
        StaffAccounts staffAccounts,
        Recipes recipes
) {
    public record Customers(long total, long newLast7Days) {
    }

    public record StaffAccounts(long total, ByRole byRole) {
    }

    public record ByRole(
            @JsonProperty("MANAGER") long manager,
            @JsonProperty("STAFF") long staff,
            @JsonProperty("BAKER_STAFF") long bakerStaff
    ) {
    }

    public record Recipes(long published) {
    }
}
