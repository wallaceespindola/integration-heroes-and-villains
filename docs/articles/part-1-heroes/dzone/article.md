<!--
Platform: DZone
Status: working draft. The author will rewrite this text himself before submitting, because DZone does not accept AI-written text.
Type: Analysis
Meta description: Where ten integration patterns sit in an order platform, the interfaces between them, how each one fails and what CI should check.
TL;DR: A reference architecture for an order platform: where ten integration patterns sit, which interfaces connect them, how each fails, and a rollout order.
Suggested topics: architecture, microservices, java, integration, messaging
-->

# Ten integration patterns in practice: a reference architecture

![Abstract teal and violet light trails on a dark background, with the words "Ten patterns"](banner.jpg)

**TL;DR:** This reference architecture places ten integration patterns in four parts of an order platform: the edge, the producer, the transport and the consumer. It shows the interfaces between them, the failure each one leaves behind, the tests to run in CI (continuous integration) and an order for the rollout.

Take an example order platform. A customer places an order over HTTP, the order service stores it, billing charges a card, the warehouse reserves stock and a loyalty service adds points. Every step after the first crosses a process boundary, and every one of them can fail after the previous one succeeded.

The patterns that deal with this are well documented one at a time. What I find harder to get from the catalogs is the placement: which component owns the pattern, what it needs from its neighbors and what still goes wrong once it's there. This article works through that for ten patterns, with code from the [companion repository](https://github.com/wallaceespindola/integration-heroes-and-villains), which is Java 25 with H2 and Resilience4j. The repo is a set of small classes with tests. It has no real broker and no deployment, so the parts about running it in production are design advice and I have no production numbers to report.

The repo gives each pattern a character name as a memory aid. I use them once each here so you can find the matching class. Seven of the ten have one; the gateway, the queue and event-driven architecture as a whole don't. A second article covers the same system from the side of its failure modes.

## Four zones, ten components

The first design decision is which zone each pattern belongs to.

![Map of ten integration patterns in four zones: the API gateway at the edge, the transactional outbox and saga inside the producer, events, publish/subscribe, content-based router and message queue in transit, and the message translator, idempotent consumer and circuit breaker inside the consumer](diagrams/hero-map.jpg)

*Figure 1: The four zones, from the edge down to the consumer. Teal boxes run inside a service. Indigo boxes are shared infrastructure or cross service boundaries.*

At the edge, the API (Application Programming Interface) gateway, or The Gatekeeper, handles routing and access control for clients. It holds no order state. Once somebody puts an order rule in it, every team's release depends on the gateway's release.

Inside the producer there are two stateful components. The transactional outbox (The Outbox Warden) shares the order service's database, because the pattern only works if the event row and the order row commit together. The saga (The Orchestrator) coordinates the steps that span services and runs compensating actions when one fails. I'd keep it in the service that owns the business process, which here is ordering.

The transport zone has four patterns that are easy to blur:

- Event-driven architecture (The Event Master) is the style: services publish facts such as `OrderPlaced` and don't know who listens.
- Publish/subscribe (The Multiplier) gives every subscriber its own copy of the message.
- The message queue (The Messenger) hands each message to one worker and buffers the load.
- The content-based router (The Navigator) picks a destination from what the message contains.

In this platform `OrderPlaced` goes through publish/subscribe, since billing, warehouse and loyalty all need it. Each of them then has its own queue, so a slow warehouse builds a backlog without holding up billing.

The consumer zone has the translator (The Translator), which turns external contracts into the consumer's own model, the idempotent consumer (The Deduplicator), and a circuit breaker (The Circuit Guardian) around calls that leave the service. A breaker belongs on any synchronous remote call, so the order service would have one too if it called a pricing service.

## The two interfaces everything depends on

Most of these components meet at two small types. The first is the message:

```java
/** A message on the wire. The id is stable across redeliveries; the version orders messages of one order. */
public record Message(String id, String type, String orderId, long version, String payload) {
}
```

Each field exists because a component further down reads it. The router reads `type`, deduplication reads `id`, and anything that restores ordering reads `orderId` with `version`. If the producer leaves one out, the consumer can't reconstruct it. A consumer that generates its own id on receipt, for example, gives the two copies of a redelivered message two different ids.

So I'd review the envelope before I review any broker configuration. Payloads can evolve behind a translator, while a missing message id means changing every producer.

The second is what the components need from a broker:

```java
@FunctionalInterface
public interface Broker {
    void publish(Message message);
}
```

The contract that matters isn't visible in the signature: when `publish` returns normally, the broker has accepted the message. The outbox relay depends on that. An adapter that sends asynchronously and returns before the acknowledgement would satisfy the compiler and lose events, so the real adapter has to wait for the broker's confirmation or throw.

The router and the publish/subscribe class in the repo implement `Broker` as well, which lets you put one behind the other without the relay knowing.

## Producer side: the relay's order of operations

The order service writes the order and the event in one local transaction and never talks to the broker. The [transactional outbox description on microservices.io](https://microservices.io/patterns/data/transactional-outbox.html) calls the second half the message relay, a separate process that sends the stored messages. This is the loop from `OutboxWarden`:

```java
    // Simplified: one relay instance; use SELECT ... FOR UPDATE SKIP LOCKED or CDC when you run several
    public int relay() {
        List<Pending> batch = database.inTransaction(OutboxWarden::unpublished);
        for (Pending pending : batch) {
            broker.publish(pending.message());
            database.inTransaction(connection -> markPublished(connection, pending.seq()));
        }
        return batch.size();
    }
```

Publishing comes first and marking comes second. A crash between the two lines leaves the row unmarked, so the next run publishes it again with the same id. Swap the lines and the same crash loses the event. The microservices.io page lists this duplicate as a known issue of the pattern and concludes that the consumer must be idempotent.

Three design points follow from this short loop.

**A failing publish stops the batch.** The exception leaves the loop, so later rows wait and the send order is kept. It also means one row the broker always refuses (too large, for instance) blocks everything behind it. You need a retry limit and a place to park such a row, and the example has neither.

**Ordering and parallelism pull against each other.** One relay keeps `seq` order. Several relays that skip each other's locked rows can send two events of the same order at the same time, in either order. If you need the throughput, split the work by order id, or read the database log with change data capture (CDC, for example Debezium).

**The table is an operational object.** The example keeps published rows forever and has no creation timestamp. I'd add a timestamp so you can alert on the age of the oldest unpublished row, and a cleanup job for the published ones.

![Row of black server racks with overhead cable trays in a bright data center](images/server-racks.jpg)

*Photo by [imgix](https://unsplash.com/@imgix) on [Unsplash](https://unsplash.com/photos/klWUhr-wPJ8)*

## Consumer side: one transaction for the id and the effect

The consumer now has to accept that the same message can arrive twice. The Enterprise Integration Patterns catalog describes two ways to get there in its [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) entry: remove duplicates explicitly, or define the message so that repeating it is harmless. "Set status to paid" is harmless to repeat. "Charge 49.90" isn't, so billing needs explicit deduplication:

```java
    /** Returns true if the effect ran, false if this message was already processed. */
    public boolean handle(Message message, Effect effect) {
        return database.inTransaction(connection -> {
            if (!firstTime(connection, message.id())) {
                return false;
            }
            effect.apply(connection, message);
            return true;
        });
    }
```

`firstTime` inserts into a table whose primary key is the consumer name plus the message id. The database decides who is first, so there's no gap between a check and a write. The effect receives the same `connection`, which is the important part of the `Effect` interface: if the charge fails, the id rolls back with it and a redelivery can try again.

![Sequence diagram: the order service inserts order and outbox row in one transaction, the relay publishes m-1 and crashes before marking it, restarts and publishes m-1 again, and the billing consumer records the id with the charge the first time and skips the duplicate](diagrams/outbox-to-consumer.jpg)

*Figure 2: A crash in the relay becomes a duplicate on the wire, and the consumer absorbs it.*

The guarantee stops at the database. If the effect is a call to an external card provider, that call doesn't roll back, and you need to send the provider an idempotency key derived from the message id. Without one, a crash after the provider charged the card and before the local commit leads to a second charge.

Two smaller things to check before reusing the class. It recognizes a duplicate by catching `SQLIntegrityConstraintViolationException`, which works with H2 in the tests. It won't work as is on PostgreSQL: the driver throws a different exception, and the failed insert aborts the transaction. There, use `INSERT ... ON CONFLICT DO NOTHING` and check the update count. And `processed_message` grows with every message, so ids need an expiry that is longer than the longest redelivery or replay you intend to support.

## Outbound calls: the breaker inside the retry

Billing also makes synchronous calls. The repo wraps them with Resilience4j, and the nesting is the design decision here (configuration as in `CircuitGuardian`, trimmed):

```java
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
```

And the call itself:

```java
    public <T> T call(Supplier<T> remoteCall, Supplier<T> fallback) {
        try {
            return Retry.decorateSupplier(retry, CircuitBreaker.decorateSupplier(breaker, remoteCall)).get();
        } catch (RuntimeException failedOrOpen) {
            return fallback.get();
        }
    }
```

The breaker sits inside the retry, so it counts every attempt. When it opens, the retry sees `CallNotPermittedException`, which it's told to ignore, and the caller gets the fallback right away.

Two gaps to close in a real service. The class has no timeout, so a dependency that hangs keeps the calling thread until the HTTP client gives up. Set the timeout in that client. The `catch` is also broad: a bug in the calling code gets the fallback as well, so record the exception before you return it. For a card payment there may be no honest fallback, and then the message should go back to the queue for a later attempt.

The numbers in the config are example values. Thresholds set wrong are this pattern's main weakness, because a window of 10 calls means something different at 5 requests a minute and at 500 a second.

## What still fails after the pattern is in place

This is the table I'd want in a design review. Each row assumes the pattern is implemented correctly.

| Component | State it owns | Remaining failure | What to watch |
| --- | --- | --- | --- |
| API gateway | Routes, access rules | Becomes a bottleneck for all clients | Gateway latency apart from backend latency |
| Outbox and relay | `outbox` table | Late events, duplicates | Age of the oldest unpublished row |
| Saga | Progress of each process | A compensation fails halfway | Processes open longer than expected |
| Events | Published contracts | Consumers read stale data for a while | Delay from publish to processed |
| Publish/subscribe | Subscriptions | Hard to trace one order end to end | A correlation id in every log line |
| Message queue | Waiting messages | Backlog grows without an error | Queue depth and message age |
| Router | Routing rules | Rules grow into a new tangle | Dead letters by message type |
| Translator | Contract mappings | Syntax matches, meaning doesn't | Contract tests, value range checks |
| Idempotent consumer | Processed ids | Unstable or expired ids | Rate of skipped duplicates |
| Circuit breaker | Failure window | Opens too early or too late | State changes, fallback rate |

The saga row deserves a closer look, because the repo's version is deliberately small. It keeps its progress in memory, so a crash forgets which steps ran. It also runs compensations in a plain loop, so if undoing the hotel throws, the flight is never undone. A real one persists each step and retries compensations, which is what engines such as Temporal and Camunda are for. The [saga page on microservices.io](https://microservices.io/patterns/data/saga.html) adds the other cost: sagas have no isolation, so concurrent ones can see each other's half-finished work and you design countermeasures for that.

## The checks that belong in CI

The guarantees above rest on details that a refactoring can undo without anyone noticing, such as which of two lines runs first. The companion repo has 21 tests in 7 classes, and its workflow runs all of them on every pull request with one step:

```yaml
      - name: Build and test
        run: mvn -B verify
```

The test I'd copy first simulates the crash from the relay section:

```java
    @Test
    void limitCrashAfterPublishDeliversTwiceWithTheSameId() {
        new OrderService(database).place("order-1", AMOUNT);
        var crashing = new OutboxWarden(database, message -> {
            delivered.add(message);
            throw new IllegalStateException("crash before marking as published");
        });
        assertThrows(IllegalStateException.class, crashing::relay);

        new OutboxWarden(database, delivered::add).relay();

        assertEquals(2, delivered.size());
        assertEquals(delivered.get(0).id(), delivered.get(1).id());
    }
```

It asserts the duplicate, which looks odd until you see it as documentation of the interface. The second assertion is the one consumers rely on. If a refactoring starts generating the id at publish time, this test fails before billing charges twice.

For a real platform I'd add three checks that the repo doesn't have:

- A dependency rule that only the relay module may import the broker client, so nobody adds a direct publish to the order service next year.
- A contract test per consumer that feeds every supported schema version through its translator.
- The deduplication and outbox tests run again on the production database engine, since locking and driver exceptions differ from H2.

## A rollout order that keeps each step safe

The order matters because some patterns create work for others. This is how I'd sequence it on a platform that already exchanges messages. If your services mostly call each other over HTTP, do step 4 first.

1. Add `id`, `type`, `orderId` and `version` to the message envelope. Nobody reads them yet, so this is a compatible change if consumers ignore unknown fields.
2. Make consumers idempotent, starting with the one that moves money. Duplicates are possible already, so this helps before anything else changes.
3. Move producers to the outbox. The relay's duplicates now land on consumers that can handle them.
4. Put timeouts on every outbound call, then breakers. A breaker can't count a call that never returns.
5. Introduce publish/subscribe, routing and translators where a new consumer or a second contract version calls for them.
6. Add the saga when a process spans services and needs undoing. Its messages go through the outbox too.

Steps 2 and 3 are the pair I wouldn't reorder. An outbox in front of a consumer that can't recognize duplicates swaps lost orders for double charges.

## Where it doesn't pay off

If ordering, billing and stock can live in one database, a local transaction replaces the outbox, the deduplication table and the saga together. For one team with moderate load, I'd start there and split later.

The outbox is also more than you need when losing an occasional event is acceptable, as with some analytics feeds. Operations that are naturally idempotent don't need a table of processed ids. A gateway in front of a single service mostly adds a hop.

Even where the patterns fit, count the running costs: a relay to operate, two tables to clean, dead letters somebody has to read, and events that arrive later than a direct call would. Asynchronous messaging removes the need for both sides to be up at the same time. Both sides still have to agree on the schema and its meaning.

## Wrapping up

Placement decides whether these patterns work. The outbox has to share the producer's database, the processed ids have to share the consumer's transaction, and the breaker has to sit inside the retry. The message envelope connects them, so it's the first thing I'd review, followed by the failure left over in each component.

Which of these components gave you the most trouble once it was running, and was it the pattern or its placement? Let me know in the comments.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
