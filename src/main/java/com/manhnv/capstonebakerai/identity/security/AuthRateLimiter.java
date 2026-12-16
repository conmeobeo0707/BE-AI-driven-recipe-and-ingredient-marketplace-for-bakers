package com.manhnv.capstonebakerai.identity.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.EstimationProbe;
import io.github.bucket4j.TimeMeter;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;

/**
 * In-memory "N attempts per window" limits for the auth endpoints.
 * <p>
 * A bucket allows {@code capacity} attempts and gets all of them back once the window has passed
 * (counted from the bucket's first attempt), so "10 per 5 minutes" means exactly that: the 11th
 * attempt within the window is refused however slowly the attempts come.
 */
@Component
public class AuthRateLimiter {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(Duration.ofHours(2))
            .build();

    private final TimeMeter timeMeter;

    public AuthRateLimiter() {
        this(TimeMeter.SYSTEM_MILLISECONDS);
    }

    /** For tests: a clock that can be moved forward. Spring uses the no-argument constructor. */
    public AuthRateLimiter(TimeMeter timeMeter) {
        this.timeMeter = timeMeter;
    }

    /** Uses one attempt if one is left. */
    public ConsumptionProbe consume(String key, int capacity, Duration window) {
        return bucket(key, capacity, window).tryConsumeAndReturnRemaining(1);
    }

    /**
     * How long until one more attempt is allowed, without using one; {@link Duration#ZERO} when an
     * attempt is allowed now.
     */
    public Duration waitTime(String key, int capacity, Duration window) {
        EstimationProbe probe = bucket(key, capacity, window).estimateAbilityToConsume(1);
        return probe.canBeConsumed() ? Duration.ZERO : Duration.ofNanos(probe.getNanosToWaitForRefill());
    }

    public ConsumptionProbe consumeForEmail(String action, String email, int capacity, Duration window) {
        return consume(emailKey(action, email), capacity, window);
    }

    public Duration waitTimeForEmail(String action, String email, int capacity, Duration window) {
        return waitTime(emailKey(action, email), capacity, window);
    }

    private Bucket bucket(String key, int capacity, Duration window) {
        return buckets.get(key, ignored ->
                Bucket.builder()
                        .withCustomTimePrecision(timeMeter)
                        .addLimit(limit -> limit
                                .capacity(capacity)
                                .refillIntervally(capacity, window))
                        .build()
        );
    }

    private String emailKey(String action, String email) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        return action + ":email:" + hash(normalizedEmail);
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
