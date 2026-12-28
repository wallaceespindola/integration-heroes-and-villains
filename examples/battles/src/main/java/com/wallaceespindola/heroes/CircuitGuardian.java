package com.wallaceespindola.heroes;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.function.Supplier;

/** Circuit Breaker around every attempt, with a small, jittered retry outside it. */
public final class CircuitGuardian {

    private final CircuitBreaker breaker;
    private final Retry retry;

    public CircuitGuardian(String dependency) {
        breaker = CircuitBreaker.of(dependency, CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build());
        retry = Retry.of(dependency, RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(IntervalFunction.ofExponentialRandomBackoff(Duration.ofMillis(10), 2.0, 0.5))
                .ignoreExceptions(CallNotPermittedException.class)
                .build());
    }

    public <T> T call(Supplier<T> remoteCall, Supplier<T> fallback) {
        try {
            return Retry.decorateSupplier(retry, CircuitBreaker.decorateSupplier(breaker, remoteCall)).get();
        } catch (RuntimeException failedOrOpen) {
            return fallback.get();
        }
    }

    public CircuitBreaker.State state() {
        return breaker.getState();
    }
}
