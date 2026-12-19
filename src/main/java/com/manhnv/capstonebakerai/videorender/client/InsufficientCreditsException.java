package com.manhnv.capstonebakerai.videorender.client;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shotstack refused a paid generation because the account has too few credits. */
@Getter
public class InsufficientCreditsException extends ResponseStatusException {

    private static final Pattern AVAILABLE = Pattern.compile("\"available\"\\s*:\\s*(\\d+(?:\\.\\d+)?)");

    /** Credits left; null when Shotstack didn't say. */
    private final Double available;

    public InsufficientCreditsException(String body, Throwable cause) {
        super(HttpStatus.PAYMENT_REQUIRED, "Shotstack không đủ credit", cause);
        Matcher matcher = AVAILABLE.matcher(body == null ? "" : body);
        available = matcher.find() ? Double.valueOf(matcher.group(1)) : null;
    }
}
