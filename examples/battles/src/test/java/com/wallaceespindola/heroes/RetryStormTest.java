package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Retry Storm and The Cascade vs. The Circuit Guardian (Circuit Breaker with limited, jittered retry). */
class RetryStormTest {

    private static final int REQUESTS = 100;

    private final AtomicInteger hits = new AtomicInteger();

    private String failingService() {
        hits.incrementAndGet();
        throw new IllegalStateException("503");
    }

    private String retryThreeTimes(java.util.function.Supplier<String> call) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return call.get();
            } catch (IllegalStateException retryImmediately) {
                // the anti-pattern: no backoff, no limit across layers
            }
        }
        throw new IllegalStateException("gave up");
    }

    @Test
    void attackRetriesInTwoLayersMultiplyTheLoadByNine() {
        for (int request = 0; request < REQUESTS; request++) {
            try {
                retryThreeTimes(() -> retryThreeTimes(this::failingService));
            } catch (IllegalStateException expected) {
                // every request fails anyway
            }
        }

        assertEquals(900, hits.get());
    }

    @Test
    void defenseBreakerOpensAndSparesTheFailingService() {
        var guardian = new CircuitGuardian("recommendations");
        for (int request = 0; request < REQUESTS; request++) {
            assertEquals("bestsellers", guardian.call(this::failingService, () -> "bestsellers"));
        }

        assertEquals(10, hits.get());
        assertEquals(CircuitBreaker.State.OPEN, guardian.state());
    }
}
