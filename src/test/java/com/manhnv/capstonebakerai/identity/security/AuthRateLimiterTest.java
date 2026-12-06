package com.manhnv.capstonebakerai.identity.security;

import io.github.bucket4j.TimeMeter;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for AuthRateLimiter: "N attempts per window" must hold however slowly the attempts come.
 */
class AuthRateLimiterTest {

    private static final String KEY = "/api/v1/auth/login:127.0.0.1";
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);

    private final ManualClock clock = new ManualClock();
    private final AuthRateLimiter limiter = new AuthRateLimiter(clock);

    private static class ManualClock implements TimeMeter {
        private long nanos;

        void advance(Duration duration) {
            nanos += duration.toNanos();
        }

        @Override
        public long currentTimeNanos() {
            return nanos;
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }
    }

    @Test
    void consume_10AttemptsOneEvery20Seconds_shouldRefuseThe11thWithinTheWindow() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(limiter.consume(KEY, 10, FIVE_MINUTES).isConsumed()).isTrue();
            clock.advance(Duration.ofSeconds(20));
        }

        assertThat(limiter.consume(KEY, 10, FIVE_MINUTES).isConsumed()).isFalse();
    }

    @Test
    void consume_afterTheWindow_shouldAllowAllAttemptsAgain() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            limiter.consume(KEY, 10, FIVE_MINUTES);
        }
        clock.advance(FIVE_MINUTES);

        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(limiter.consume(KEY, 10, FIVE_MINUTES).isConsumed()).isTrue();
        }
    }

    @Test
    void waitTime_whenAttemptsLeft_shouldBeZeroAndUseNothing() {
        for (int check = 1; check <= 20; check++) {
            assertThat(limiter.waitTime(KEY, 10, FIVE_MINUTES)).isZero();
        }

        assertThat(limiter.consume(KEY, 10, FIVE_MINUTES).getRemainingTokens()).isEqualTo(9);
    }

    @Test
    void waitTime_whenUsedUp_shouldBeTheTimeLeftInTheWindow() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            limiter.consume(KEY, 10, FIVE_MINUTES);
        }
        clock.advance(Duration.ofMinutes(2));

        assertThat(limiter.waitTime(KEY, 10, FIVE_MINUTES)).isEqualTo(Duration.ofMinutes(3));
    }

    @Test
    void forEmail_shouldNormalizeTheEmailAndKeepActionsApart() {
        for (int attempt = 1; attempt <= 5; attempt++) {
            limiter.consumeForEmail("login", "An@Example.com ", 5, Duration.ofMinutes(15));
        }

        assertThat(limiter.waitTimeForEmail("login", "an@example.com", 5, Duration.ofMinutes(15))).isPositive();
        assertThat(limiter.waitTimeForEmail("verify-email", "an@example.com", 5, Duration.ofMinutes(15))).isZero();
    }
}
