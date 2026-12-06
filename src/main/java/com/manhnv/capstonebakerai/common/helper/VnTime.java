package com.manhnv.capstonebakerai.common.helper;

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
}
