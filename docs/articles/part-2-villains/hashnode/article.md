---
title: "How 100 requests become 900: retries under the hood"
platform: Hashnode
author: Wallace Espindola
subtitle: "Two layers of three attempts multiply load by nine. A call-by-call look at why, and at how a circuit breaker cuts the same traffic to 10 calls"
description: "Why two retry layers turn 100 requests into 900 calls, and how a Resilience4j breaker inside a jittered retry stops at 10, traced call by call."
tags: [java, resilience4j, microservices, distributed-systems, testing]
---

![Dark blue banner with green light ribbons crossing at a bright point, with the words 100 becomes 900](banner.png)

# How 100 requests become 900: retries under the hood

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** Retry attempts multiply across layers, so two layers of three turn 100 failing requests into 900 calls. One retry around a circuit breaker cuts that to 10. This article traces both numbers call by call and shows which settings they depend on.

Picture a recommendation service that starts answering 503 on a busy afternoon. The product page calls it through a client library that tries three times. The gateway in front of the product page also tries three times, because someone added that a year earlier for a different reason. Each setting looks modest in its own config file, and nobody has ever seen them on the same screen.

That's an example I made up, but the arithmetic behind it runs as a test in [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains). The repo gives integration failure modes and patterns comic names. Of its ten villains, this article needs two: Retry Storm (uncontrolled retries) and The Cascade (cascading failure). Their opponent is The Circuit Guardian (Circuit Breaker), one of the heroes that have their own companion article.

Both numbers in this article, 900 and 10, are counts from a deterministic test on Java 25 with Resilience4j 2.4.0. They tell you how many calls reach the failing service. They say nothing about latency or throughput, and I didn't measure those.

## Three times three

The test has a service that always fails and counts how often it was hit, plus a naive retry helper. Both are from `RetryStormTest`:

```java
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
```

The attack wraps the helper in itself, one layer for the client library and one for the caller above it:

```java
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
```

Follow one request. The inner loop calls the service three times, runs out of attempts and throws "gave up". To the outer loop that is one failed attempt, so it starts the inner loop again, and then once more. That makes 3 x 3 = 9 calls per request, and 100 requests make 900.

The multiplication comes from the last line of the helper. When the inner layer gives up, it throws an ordinary failure, and the outer layer can't tell "this failed once" from "this failed three times and I already tried everything". The knowledge that the budget is spent gets lost at the boundary. In a real system it usually gets lost at a network hop, where all that comes back is a status code.

A third layer of three would make it 27 calls per request. The growth is exponential in the number of layers, which is why I'd count layers before I tuned any attempt limit. Microsoft's [guidance on transient faults](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) gives the same advice for most cases: "avoid implementations that include duplicated layers of retry code".

## The timing makes it worse

While the service is healthy, none of this shows. The first call succeeds, both loops return, and 100 requests make 100 calls. The factor of nine only appears when every attempt fails, so the load rises at the moment the service is least able to take it. If the 503s came from overload, the retries add to the cause.

The callers suffer as well. A request that is still retrying holds its thread and its connection. When enough of them pile up, the product page runs out of threads and stops answering, even for visitors who would never look at a recommendation. That is how a retry storm feeds The Cascade: the failure climbs from an optional service to the page that called it.

Backoff alone doesn't fix the count. If you put a delay between the attempts in the test, it would still assert 900. The calls would only be spread over a longer time. That helps with a brief fault, and jitter (a random part in each delay) keeps clients from retrying in step. When the service stays down, though, somebody has to decide to stop calling it.

![Dense evening traffic with headlights on, queuing on an elevated highway and on the road beneath it](images/night-traffic.jpg)

*Photo by [Marcel R](https://unsplash.com/@worldsofmaru) on [Unsplash](https://unsplash.com/photos/wU089-5b5pc)*

## A retry with a breaker inside it

`CircuitGuardian` combines the two mechanisms. Here is the class trimmed to its configuration and the call:

```java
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
```

Read the `decorateSupplier` line from the inside out. The breaker wraps the remote call, and the retry wraps the breaker. So every attempt, first or repeated, asks the breaker for permission, and every attempt that goes through is recorded as its own success or failure.

The breaker keeps the outcomes of the last 10 calls. It doesn't compute a failure rate until it has 10 of them, and it opens when that rate reaches 50%. While it's open, it throws `CallNotPermittedException` without calling the service.

`maxAttempts(3)` counts the first call, so it means two retries at most. The waits are about 10 ms and then 20 ms, each randomized by up to half in either direction. (Those are values for a fast test. Real ones depend on how long the dependency takes to recover.)

## Counting to ten

The defense test sends the same 100 requests through one guardian, and the service still fails every time:

```java
    @Test
    void defenseBreakerOpensAndSparesTheFailingService() {
        var guardian = new CircuitGuardian("recommendations");
        for (int request = 0; request < REQUESTS; request++) {
            assertEquals("bestsellers", guardian.call(this::failingService, () -> "bestsellers"));
        }

        assertEquals(10, hits.get());
        assertEquals(CircuitBreaker.State.OPEN, guardian.state());
    }
```

Here is where the 10 comes from, request by request:

| Request | Attempts that reach the service | Failures recorded so far | What happens |
| --- | --- | --- | --- |
| 1 | 3 | 3 | Three failures, then the fallback |
| 2 | 3 | 6 | Same |
| 3 | 3 | 9 | Same, and the breaker still has too few calls to judge |
| 4 | 1 | 10 | The window fills at 100% failures and the breaker opens; the second attempt is refused |
| 5 to 100 | 0 | 10 | Refused on the first attempt, straight to the fallback |

The switch happens inside request 4. Its first attempt is the tenth recorded call, and the failure rate is now 100%, well past the threshold. The breaker opens, but the caller of that attempt still gets the original `IllegalStateException`, because the call did happen. The retry sees an ordinary failure, waits its few milliseconds and tries again. This time the breaker answers with `CallNotPermittedException`. The retry is configured to ignore that exception, which in Resilience4j means "don't retry it", so it goes straight up to the `catch` in `call` and the fallback returns "bestsellers".

So 3 + 3 + 3 + 1 = 10. The open state lasts 30 seconds and the whole loop finishes long before that, which is why the test can also assert that the breaker is still `OPEN` at the end.

Two separate changes add up here. Dropping from two retry layers to one would take 900 down to 300 by itself. The breaker takes it from 300 to 10.

## The number moves when the settings move

The 10 is a property of this exact composition. Change one piece and you can work out the new count the same way. The repo doesn't have tests for these variants, so treat them as exercises.

**Swap the order.** If the breaker wraps the retry, it sees one outcome per request instead of one per attempt. It then needs 10 whole requests to fill its window, and each of them makes three calls. The service takes 30 calls before the breaker opens, three times as many. The breaker also can't interrupt a request that is halfway through its attempts.

**Remove `ignoreExceptions`.** The service still gets 10 calls, so the assertion on `hits` stays green. The callers pay instead: every refused request now waits and asks again twice, only to get the same answer. An open breaker is supposed to make failure fast, and this undoes it. Microsoft's [Circuit Breaker page](https://learn.microsoft.com/en-us/azure/architecture/patterns/circuit-breaker) asks for the same thing, that retry logic be sensitive to the breaker's exceptions and stop when it signals the fault isn't transient. If you copy one line from this article, I'd make it that one.

**Leave the window at its default.** Resilience4j's defaults are a window of 100 calls and a minimum of 100 calls. In this test the breaker would let 100 calls through before it had an opinion. On a service with little traffic, that many calls can take a long time to collect, and the breaker sits there closed through the whole incident.

The minimum has a reason to exist. With `minimumNumberOfCalls(1)`, a single failed call after startup is a 100% failure rate, and the breaker would open on noise. Ten is a value that makes the example easy to follow. For a real dependency I'd derive it from the traffic: how many failed calls am I willing to send before I stop?

## What happens after the breaker opens

The test ends with an open breaker, but a production system has to come back from there. These are the three states:

![State diagram of a circuit breaker: closed lets calls through and moves to open when the failure rate reaches the threshold; open fails fast and uses the fallback, and moves to half-open when the wait time is over; half-open allows a few trial calls and moves to closed if they succeed or back to open if they fail](diagrams/breaker-states.png)

After 30 seconds, the next call moves the breaker to half-open. It lets a limited number of trial calls through and judges the dependency on those. `CircuitGuardian` doesn't set that number, so the library default of 10 applies. If the service is still failing, those trials fail and the breaker opens for another 30 seconds.

That gives you the steady cost of a long outage. With this configuration, one guardian sends 10 calls to open the breaker and then up to 10 more for each trial round. The load on the failing service is now set by the breaker's configuration, however many visitors arrive. A slow recovery also gets some protection, because the full traffic doesn't return until the trials pass.

The guardian's state lives in memory, per instance. Twenty instances of the product page mean twenty breakers, each learning on its own that the service is down, so 10 calls become 200. That's still bounded, but it's a number to know before you set the window.

## Where it doesn't pay off

The test is sequential, and that flatters the result. A breaker decides when a call starts. If 50 calls are already in flight when the tenth failure comes in, those 50 still reach the service. The real count under concurrency is 10 plus whatever was on its way, and capping that is a job for a bulkhead (a limit on concurrent calls).

There's also no timeout in `CircuitGuardian`. A service that answers 503 fails quickly, but one that hangs keeps the caller waiting, and the breaker can't record an outcome for a call that hasn't finished. Put a timeout on the HTTP client first. Without one, The Cascade gets its threads whether or not you have a breaker.

I'd also want these checked before reusing the class:

- **Idempotency:** a call that timed out may have worked. Retrying a read is fine, but retrying a payment without an idempotency key can charge twice, and no breaker setting changes that.
- **Which failures count:** the class retries every exception except the breaker's own. A validation error will fail the same way three times and push the breaker towards open while the dependency is healthy.
- **The fallback:** "bestsellers" is a reasonable answer for a recommendation. For a price or a stock level there may be no honest substitute, and then a fast, clear error is the better result.
- **Alerting:** the fallback hides the failure from the user, and from you too if nobody watches the breaker's state. The original fault still needs fixing.

For an in-process call, a breaker is just extra state. And for a nightly job with one caller and no hurry, a single retry with backoff is probably enough.

## Finding the multiplication in your own system

You don't need the library to start. Pick one call that crosses several services and do this:

1. List every place that retries it: SDK, HTTP client, gateway, service mesh, message listener and the user's browser.
2. Multiply the attempts, counting the first call as one. That product is your worst case.
3. Choose the one layer that should retry, and set the others to a single attempt.
4. Put the breaker inside that retry, and make the retry skip the breaker's refusals.
5. Write the test that counts calls against a service that always fails.

Step 5 is the cheapest protection I know against the setting somebody adds next year. A counter and an always-failing stub are enough. The Microsoft guidance goes one step further with a retry budget, a cap on total retries per process, because per-request limits don't stop many concurrent requests from retrying a few times each.

## Wrapping up

Retries multiply because each layer hides its spent attempts from the one above. That took 100 requests to 900 calls. Keeping one retry layer and asking a breaker before every attempt brought it down to 10, and those 10 are the sample the breaker needs before it can judge. Both tests are in `RetryStormTest`. Run `make test`, then change the window size and see if you can predict the new number.

What's the worst product you get when you multiply the retry attempts along one of your own call paths? I'd like to hear in the comments.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
