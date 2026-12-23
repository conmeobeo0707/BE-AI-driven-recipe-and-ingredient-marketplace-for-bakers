package com.manhnv.capstonebakerai.common.helper;

import org.mapstruct.Named;
import tools.jackson.databind.util.StdConverter;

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

    /** UTC wall-clock timestamps are used for persisted instants and reservation deadlines. */
    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    public static LocalDateTime nowVn() {
        return LocalDateTime.now(VN);
    }

    @Named("toVnDate")
    public static LocalDate toVnDate(LocalDateTime utc) {
        return utc == null ? null : toVn(utc).toLocalDate();
    }

    /** For API fields that directly expose UTC LocalDateTime values from persistence. */
    public static class UtcToVn extends StdConverter<LocalDateTime, LocalDateTime> {
        @Override
        public LocalDateTime convert(LocalDateTime utc) {
            return toVn(utc);
        }
    }

    public static LocalDate today() {
        return LocalDate.now(VN);
    }
}
