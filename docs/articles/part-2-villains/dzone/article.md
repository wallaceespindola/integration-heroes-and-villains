<!--
Platform: DZone
Status: working draft. The author will rewrite this text himself before submitting, because DZone does not accept AI-written text.
Type: Analysis
Meta description: Ten integration failure modes, the signal that reveals each one, how to contain it at runtime and the tests that keep it from coming back.
TL;DR: Ten integration failure modes: the signal that reveals each one, how to contain it at runtime, and which deterministic tests belong in your CI pipeline.
Suggested topics: architecture, microservices, java, testing, resilience
-->

# Integration failure modes in practice: detect, contain, test

![Abstract cyan light trails on a dark violet background, with the words "Failure modes"](banner.jpg)

**TL;DR:** Many integration failures don't raise an error where they happen. For ten common failure modes, this article gives a signal that detects each one, a way to contain it at runtime and, where possible, a small Java test that reproduces it.

A service can answer its health check, return 200 on every request and still have dropped an order. The order row exists, the event was never sent, and the warehouse has no reason to complain about something it never heard of. The monitoring looks at each component, and this failure sits between two of them.

That makes integration failures a detection problem first. You need a signal that compares two sides, then a way to limit the damage while the cause is still there, then a test so the same mistake doesn't return in six months. I'll go through ten failure modes in that order.

The code is from the [companion repository](https://github.com/wallaceespindola/integration-heroes-and-villains), where each failure mode is a villain with a name. The tests are plain JUnit on Java 25 and need no broker. The runtime signals are my recommendations, and the repo doesn't implement them. A companion article covers the patterns themselves and where to place them.

## Start from the symptom

Whoever is on call sees a symptom, and several failure modes can hide behind it. For five recognizable symptoms, the path is short:

![Triage diagram from symptom to failure mode to countermeasure: charged twice leads to an idempotent consumer, order saved with nothing downstream to a transactional outbox, a cancelled order active again to ordering by key or a resequencer, one slow service slowing everything to timeouts, breaker and limited retry, and services released together to redrawing boundaries](diagrams/symptom-triage.jpg)

*Figure 1: Triage by symptom. Amber is what you see, red is the failure mode, green is the countermeasure.*

Confirm the middle box before you apply the last one. "Customer charged twice" usually points to duplicate processing, but two `OrderPlaced` events with different ids for the same purchase would look identical to support. In that case the producer created two orders and a deduplication table won't help. Comparing the message ids of the two charges settles it, provided you stored them with the charge.

## Load failures: 100 requests, 900 calls

Uncontrolled retries (Retry Storm in the repo) are the failure mode where the recovery code does the damage. One layer retrying three times looks reasonable in review. The trouble is that the layer above it does the same. The test sets up a service that always fails and two layers that each make three immediate attempts:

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

A hundred requests become 900 calls to a service that was already down. A third layer with the same policy would make it 2,700. These are exact counts from a deterministic test, so they say nothing about latency, only about multiplication.

Cascading failure (The Cascade) is what follows when callers wait for that service. Their threads fill up, they get slow, and their own callers start to time out and retry.

**Detection.** Compare calls sent to a dependency with the user requests that caused them. The ratio should stay flat for a given flow, and when it climbs while user traffic doesn't, something is retrying. For the cascade, watch threads or connections in use per dependency, together with latency at the caller.

**Containment.** Choose one layer to own retries and remove the others. Limit the attempts, add backoff with jitter, and put a breaker around each attempt. Microsoft's [transient fault guidance](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) goes a step further and recommends a retry budget, a cap on total retries across all requests in a process, because per-request limits alone can't stop many concurrent requests from overwhelming a struggling service together.

**Test.** The same load goes through a Resilience4j breaker with a window of 10 calls, a 50% threshold and one retry policy of three attempts:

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

Ten calls reach the service, the breaker opens and all hundred requests get the fallback. Assert the call count in tests like this one. A test that only checks the fallback value would pass with 900 calls behind it.

The breaker counts failures, and a hanging call isn't one until something times out. The example has no timeout, so add one in the HTTP client and give each slow dependency its own bounded pool.

## Producer failures: saved, never announced

The dual write (The Double Dealer) is the dropped order from the introduction. The service commits to its database, then publishes, and dies or gets an exception in between. The repo's `DoubleDealerTest` reproduces it with a broker that throws: one order in the table, no events delivered.

You detect it by reconciliation. Count the orders created in a window, count the ones the consumer processed, allow for normal delay and alert on the difference. It's dull work and it finds every variant of the problem, including ones nobody has named.

Reconciliation is also the containment, because its output is the list of orders to republish. The structural fix is a [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html), which stores the event in the same transaction as the order and sends it from there. It replaces loss with delay and occasional duplicates, so the consumer section below becomes a prerequisite.

Tight coupling (Dr. Tight Coupling) also starts in the producer. The order service calls billing, stock and email directly, so it needs all of them up, and adding a loyalty service means releasing the order service. The runtime signal is that its availability tracks its least available dependency. In the code, look for a list of downstream clients in the constructor that grows with every feature. Publishing an event removes the direct calls. The dependency on the event's schema stays.

![Weathered concrete wall with a grey fuse box, rows of labeled switches with red indicator lights and two starter boxes with green and red buttons](images/electrical-panel.jpg)

*Photo by [Sirius Harrison](https://unsplash.com/@siriusharrison) on [Unsplash](https://unsplash.com/photos/qg-hkr2_LLA)*

## Transit failures: lost, late or misread

Four of the ten live between the services, where neither the producer's nor the consumer's own metrics show the whole picture.

![Map of ten integration failure modes by location: dual writes and tight coupling inside the producer, message loss, out-of-order events, point-to-point links and breaking contracts in transit, duplicate processing, uncontrolled retries and cascading failure inside the consumer, and the distributed monolith across the whole system](diagrams/villain-map.jpg)

*Figure 2: Where each failure mode lives. Red ones have a location, and the amber one belongs to the system as a whole.*

### Message loss

A message can disappear (The Message Devourer) through an ordinary map lookup. A new type arrives, the consumer has no handler for it, the lookup returns null and an `if` skips it. The message is acknowledged and gone. The router in the repo closes that path by making the unknown case a destination:

```java
public final class Navigator implements Broker {

    private final Map<String, Broker> routes;
    private final Broker deadLetters;

    public Navigator(Map<String, Broker> routes, Broker deadLetters) {
        this.routes = Map.copyOf(routes);
        this.deadLetters = deadLetters;
    }

    @Override
    public void publish(Message message) {
        routes.getOrDefault(message.type(), deadLetters).publish(message);
    }
}
```

The [Dead Letter Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html) is the catalog's answer to a message the system can't deliver. Alert on its depth and on the age of its oldest entry, and break both down by message type. One new type with a steady rate means a producer released ahead of its consumer.

Dead letters contain the damage only if someone can replay them, so store the original destination and the reason with the message. This `Navigator` passes on the bare message, which is enough for a test and too little for whoever has to do the replay.

Unknown types are one way to lose a message. The others need durable storage in the broker, and acknowledgement after processing instead of on receipt.

### Point-to-point links

The Spaghetti King is the same routing problem without a router: every service holds its own connections to every other one. Nothing fails at first. Then nobody can answer which systems receive refunds, and a change of address turns into a search through several repositories. The signal is in configuration, so count the distinct service-to-service connections and watch the trend. A broker with central routing brings the count down, and its rules can grow into the same tangle in one place.

### Out-of-order events

A late event (The Sequence Breaker) corrupts state without any error. In `SequenceBreakerTest`, cancelled, placed and paid arrive in that order, and a consumer that applies the last one shows a cancelled order as paid.

Detection needs a version per order in the message. When the version isn't the next one expected, you have a gap or a stale event, and either deserves a counter. Containment depends on what the consumer needs. If it only keeps the latest state, ignoring versions older than the stored one is enough. If it needs every step, a resequencer holds the early ones:

```java
    // Simplified: in memory and unbounded; persist it and add a timeout before a lost message can block an order
    public List<Message> accept(Message message) {
        String order = message.orderId();
        long next = nextVersion.getOrDefault(order, 1L);
        if (message.version() < next) {
            return List.of();
        }
        var waiting = early.computeIfAbsent(order, _ -> new TreeMap<>());
        waiting.put(message.version(), message);

        var released = new ArrayList<Message>();
        while (waiting.containsKey(next)) {
            released.add(waiting.remove(next));
            next++;
        }
        nextVersion.put(order, next);
        return released;
    }
```

This one moves the failure. A lost message now blocks its order forever, and the repo has a test that says so (`limitOneMissingMessageBlocksTheRest`). The buffer also lives in memory, so if the consumer acknowledged the held messages, a restart loses them. Before production it needs persistence, a timeout and an alert on how long the oldest message has waited.

Partitioning by order id avoids most of this. Kafka keeps order within a partition, so events for one order stay in sequence as long as the producer sends them in sequence. Order across a whole topic isn't guaranteed, and few consumers need it.

### Contract changes

The Schema Shifter changes a message in a way that still parses. In the repo's example, version 1 sends an amount of 49.90 and version 2 sends 4990 in minor units. A consumer that reads the new number under the old contract books 4,990.00, wrong by a factor of 100.

A schema registry catches a renamed or retyped field. It can't know that a number changed its unit. So detect meaning with a plausibility check on the consumer (an order total far outside the usual range goes to dead letters) and prevent it with a new field name, such as `amountMinor`, whenever the meaning changes. During the transition, a translator maps both versions to one internal model, and the test asserts that both give the same order.

## Consumer failures: the same message again

Duplicate processing (The Duplicator) is normal behavior under at-least-once delivery. The consumer charges the card, crashes before acknowledging, and the broker redelivers as it should. `DuplicatorTest` shows two charges for one message id without protection and one charge with an [idempotent consumer](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html).

For detection, store the message id with the business record and look for the same id twice. A database unique constraint does this continuously and is the containment too, since the second insert fails before the second charge happens. After it's in place, keep counting the skipped duplicates. A sudden rise often means that a consumer is crashing before it acknowledges, and deduplication would otherwise hide that from you.

The protection covers effects in the same database. A charge at an external provider needs that provider's idempotency key.

## The failure mode without a location

Lord Distributed Monolith has no failing component to point at. Services have separate repositories and pipelines and still have to be released together. No test in the repo covers it, and I don't think a unit test can.

The signals are in delivery data: pull requests that span several repositories for one feature, releases that list a required order, a database schema that two services both read. Containment is limited to stopping new shared tables and making contract changes backward compatible, so that each release can go alone. The repair is moving boundaries, and sometimes merging two services that never had a reason to be apart. Adding events between them doesn't fix a bad boundary.

## Signals on one page

If I had to start from an empty dashboard, these are the ones I'd build, roughly in this order:

| Signal | Reveals | First containment step |
| --- | --- | --- |
| Orders created minus orders processed, after a delay | Dual writes, message loss | Republish the difference |
| Dead-letter depth and age, by type | Message loss, contract changes | Pause the producer's rollout, fix, replay |
| Calls to a dependency per user request | Retry storm | Turn off retries in all layers but one |
| Threads in use per dependency | Cascading failure | Shorten the timeout, open the breaker |
| Skipped duplicates per consumer | Duplicate processing, crash loops | Look at consumer restarts |
| Version gaps and longest wait per order | Out-of-order events | Fetch current state from the source |
| Values outside the expected range | Changed meaning in a contract | Send to dead letters, stop booking |

Tight coupling, point-to-point links and the distributed monolith are missing from the table on purpose. They show up in repositories and release plans, so a quarterly look is a better fit than an alert.

## What CI should block

The repo's continuous integration (CI) workflow is short, and that's possible because the failures are reproduced without infrastructure. This is the job, trimmed:

```yaml
  java:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: examples/battles
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: "25"
          cache: maven
      - name: Build and test
        run: mvn -B verify
```

It runs 21 tests in 7 classes. All but one, a happy-path check for the saga, come in three kinds, visible in the method names. The `attack` tests prove the failure is real, the `defense` tests prove the countermeasure works, and the `limit` tests pin what the countermeasure doesn't do. I'd keep the third kind even under time pressure. When someone later assumes the resequencer handles lost messages, a green test called `limitOneMissingMessageBlocksTheRest` is hard to argue with.

In your own pipeline, the merge should fail when:

- a message handler has no test that delivers the same message twice
- a dependency's failure test doesn't assert how many calls went out
- a router or handler has no test for an unknown message type
- a contract change breaks a consumer's test against a stored sample of each supported version

The first three are ordinary in-process unit tests plus a review rule. The fourth needs shared samples or a contract testing tool, and somebody has to own them.

## Rolling this out on a running system

Start with measurement, because it changes nothing in production and shows you which failure you have.

1. Build the reconciliation count for your most valuable flow, usually order to payment.
2. Add dead letters with an alert to every consumer that now drops unknown types. Expect some noise in the first days, since those messages were being lost before.
3. List the retry settings of every layer on one critical path and multiply them. Remove all but one.
4. Write the redelivery test for the consumer that moves money. If it fails, fix that before you introduce an outbox.
5. Add versions to the messages, count the gaps for a while, and decide on resequencing with that count in hand.

Release each containment to one consumer first. A breaker with a bad threshold or a range check that's too strict can stop healthy traffic, and you want to learn that on a small part of it.

## Where these checks stop

The tests are deterministic and run in one process, so they show logic errors. They can't show network partitions, broker configuration mistakes, or how a real database behaves under concurrent duplicates. For those you need integration tests with the real components, and they're slower and fail for reasons of their own.

Reconciliation finds a loss after it happened, sometimes well after. Every signal here also costs attention, and an alert nobody owns turns into noise. A small system with one database and one team can skip most of this article. A local transaction rules out several of these failures, and I'd take that over detecting them.

## Summary

Integration failures sit between components, so detect them by comparing the two sides. Contain first with something you can switch on per consumer, then fix the design, and check what the fix leaves behind: the outbox duplicates, the resequencer blocks, the router collects dead letters somebody must read. Then write the test that names the limit.

Which of these ten would your current monitoring miss today? I'm curious how others handle the reconciliation part in particular. Let me know in the comments.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
