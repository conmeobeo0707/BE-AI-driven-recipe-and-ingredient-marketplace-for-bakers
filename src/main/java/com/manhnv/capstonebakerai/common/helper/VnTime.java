package com.manhnv.capstonebakerai.common.helper;

import org.mapstruct.Named;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

public class VnTime {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private VnTime() {}

    public static LocalDateTime toVn(LocalDateTime utc) {
        if (utc == null) return null;
        return utc.atZone(ZoneOffset.UTC).withZoneSameInstant(VN).toLocalDateTime();
    }

    @Named("toUtc")
    public static LocalDateTime toUtc(LocalDateTime vn) {
        if (vn == null) return null;
        return vn.atZone(VN).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    @Named("startOfDayUtc")
    public static LocalDateTime startOfDayUtc(LocalDate vnDate) {
        return vnDate == null ? null : toUtc(vnDate.atStartOfDay());
    }

    public static LocalDate today() {
        return LocalDate.now(VN);
    }
}
