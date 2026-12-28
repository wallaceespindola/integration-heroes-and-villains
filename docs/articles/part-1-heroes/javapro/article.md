# Eight integration patterns in plain, tested Java 25

![Banner with the words Heroes in Java over purple light waves](banner.png)

**By Wallace Espindola, Solution Architect**

**TL;DR:** Eight integration patterns fit in small Java 25 classes once the broker is reduced to a one-method interface. This walkthrough reads each class, explains the line that makes the pattern work and names what the class still leaves to you.

## Abstract

Outbox, idempotent consumer, circuit breaker with retry, resequencer, saga, publish/subscribe, content-based router and message translator usually reach a Java project as framework features or broker settings. This article implements them as plain classes, with JDBC (Java Database Connectivity), an in-memory H2 database and Resilience4j as the only tools. Each listing comes with the design decision behind it, the test that pins it and the shortcut I took. It's written for developers and architects who want to know what a framework should be doing before they configure one.

## One interface instead of a broker

Take an order platform as the running example. An order is placed, billing charges it, and other services want to hear about it. Between those steps sit a database commit, a network and a broker, and each of them can fail halfway.

The code is in the [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains) repository, module `examples/battles`. The classes carry character names from a series I'm building, so the outbox relay is `OutboxWarden` and the saga is `Orchestrator`. I give the pattern name with each one. This part covers the patterns, and a companion article covers the failures from the test side.

Everything rests on two types:

```java
/** The only thing the heroes need from a broker. Kafka, RabbitMQ or a list in a test all fit behind it. */
@FunctionalInterface
public interface Broker {
    void publish(Message message);
}

/** A message on the wire. The id is stable across redeliveries; the version orders messages of one order. */
public record Message(String id, String type, String orderId, long version, String payload) {
}
```

A Kafka producer or a RabbitMQ template can sit behind `Broker`. In the tests it's `delivered::add` on an `ArrayList`, or a lambda that throws. That's how the suite can stop the broker at an exact line without containers or sleeps.

`Message` carries two fields that later classes depend on. The `id` stays the same when a message is delivered again, and the `version` numbers the messages of one order. Without the first you can't recognize a duplicate, and without the second you can't see a gap.

![The eight pattern classes placed along an order flow: OrderService writes orders and outbox, OutboxWarden, Navigator and Multiplier work between services, GuardianOfOrder, Deduplicator and Translator in the consumer, Orchestrator and CircuitGuardian around remote calls](diagrams/hero-classes.png)

*Figure 1. Where each class would sit in an order flow. The repository tests them separately and doesn't wire them into one application.*

## Transactional Outbox: publish first, mark second

Saving an order and publishing an event are two operations on two systems. The [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html) turns the event into one more row that commits or rolls back with the order. Sending it becomes the job of a relay. So `OrderService` never sees a broker:

```java
public void place(String orderId, BigDecimal amount) {
    database.inTransaction(connection -> {
        insertOrder(connection, orderId, amount);
        insertOutbox(connection, new Message(UUID.randomUUID().toString(), "OrderPlaced", orderId, 1,
                amount.toPlainString()));
        return null;
    });
}
```

The lambda receives the open `Connection`, and both inserts use it. `Database.inTransaction` commits when the lambda returns and rolls back on any exception, so there's no state in which the order exists and the event doesn't.

The relay is The Outbox Warden, the class that owns the pattern's main trade-off:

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

Look at the order of the two statements in the loop. If the process dies between them, the row is still unpublished and the next run sends it again. Swap them and a crash in the same place loses the event for good. The class accepts duplicates to avoid losses, which is at-least-once delivery. `limitCrashAfterPublishDeliversTwiceWithTheSameId` pins that order.

Two details are easy to miss. Reading the batch and marking each row are separate transactions, so no database transaction stays open during a network call. And an exception from `publish` ends the loop. That keeps later events from overtaking the failed one, but a message the broker always rejects would block everything behind it, so a production relay needs an attempt counter and an alert.

The comment names the other shortcut. Two instances of this relay would read the same rows, so you need row locking with `SKIP LOCKED` or change data capture before you scale it out.

## Idempotent Consumer: the key and the effect commit together

The relay can deliver twice, so the consumer has to cope. Enterprise Integration Patterns calls this an [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) and lists explicit removal of duplicates as one way to build it. The Deduplicator takes that route with a table whose primary key is `(consumer, message_id)`:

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

private boolean firstTime(Connection connection, String messageId) throws SQLException {
    try (var insert = connection.prepareStatement(
            "INSERT INTO processed_message (consumer, message_id) VALUES (?, ?)")) {
        insert.setString(1, consumer);
        insert.setString(2, messageId);
        insert.executeUpdate();
        return true;
    } catch (SQLIntegrityConstraintViolationException alreadyProcessed) {
        return false;
    }
}
```

There is no `SELECT` before the `INSERT`. A check followed by a write leaves a gap where two threads can both find nothing, while the primary key lets only one insert win.

The claim and the effect share a connection too. If `effect.apply` throws, the rollback removes the claim along with the half-done work, and the next delivery starts clean. A version that commits the claim first would skip the retry and never charge the customer. `defenseFailedChargeCanBeRetried` pins exactly that case.

This guarantee covers effects in the same database. A call to an external card provider can't be rolled back with your connection, so there you pass an idempotency key to the provider.

Check one more thing before you copy the class. `firstTime` relies on the JDBC driver throwing `SQLIntegrityConstraintViolationException`. H2 does, and yours may use another exception type. On PostgreSQL I'd write [`INSERT ... ON CONFLICT DO NOTHING`](https://www.postgresql.org/docs/current/sql-insert.html) and look at the update count.

## Circuit Breaker with Retry: the nesting decides the load

Retry and circuit breaker answer different questions. A retry assumes the next attempt may succeed, and a breaker stops calling because it probably won't. The Circuit Guardian combines both with Resilience4j:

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

`CircuitBreaker.decorateSupplier` is the inner call, so the breaker records every attempt. Put it outside and it would record one failure per three attempts. With that change, the failing service in the test takes 30 calls before the breaker opens, compared with 10 for the version above.

Figure 2 shows where the 10 comes from. Three requests with three attempts each make nine failed calls. The first attempt of request 4 is the tenth, the window is full and the breaker opens. Attempt 2 never leaves the process.

![Sequence diagram of request 4: the retry sends attempt 1 through the circuit breaker, call 10 fails with 503, the breaker opens, attempt 2 gets CallNotPermittedException and the caller receives the fallback](diagrams/breaker-request-four.png)

*Figure 2. The request that opens the breaker. Requests 5 to 100 get the fallback without a remote call.*

`ignoreExceptions(CallNotPermittedException.class)` stops the retry from waiting on a breaker that has just said no. The randomized backoff follows [Microsoft's guidance on transient faults](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults), which recommends jitter so that clients don't synchronize their retries, and warns against duplicated layers of retry code.

The class has no timeout. A dependency that hangs never becomes a recorded failure, so set timeouts in the HTTP client under `remoteCall`. The fallback also catches every `RuntimeException`, including a `NullPointerException` in your own mapping code, and I'd log it before returning a default. Treat the thresholds as test values, since a wrong threshold is this pattern's usual weakness.

## Resequencer: release only what is contiguous

Now the events of one order arrive as cancelled, placed, paid. A [Resequencer](https://www.enterpriseintegrationpatterns.com/patterns/messaging/Resequencer.html) keeps out-of-sequence messages in an internal buffer and publishes them in order. The Guardian of Order does it with two maps:

```java
private final Map<String, Long> nextVersion = new HashMap<>();
private final Map<String, TreeMap<Long, Message>> early = new HashMap<>();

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

The `while` loop does the work. It hands over messages for as long as the next expected version is waiting, so one arrival can release several. When version 1 shows up last, the method returns 1, 2 and 3 together. The guard at the top drops anything already released.

State is kept per order, which is the scope that matters. A cancelled order doesn't care about the sequence of somebody else's payment, and a global sequence would make every order wait for every other one.

The comment is a real warning. `limitOneMissingMessageBlocksTheRest` shows version 3 waiting for a version 2 that never comes, and the buffer has no timeout. It also lives in memory, so a restart forgets both the waiting messages and the expected version. If your broker can partition by order id, use that first: Kafka keeps order within a partition. If the consumer only needs the latest state, ignoring stale versions is cheaper than buffering.

![Rack-mounted network equipment with rows of green connectors and labeled yellow fiber cables gathered to one side](images/network-switch.jpg)

*Photo by [Kirill Sh](https://unsplash.com/@kirill2020) on [Unsplash](https://unsplash.com/photos/eVWWr6nmDf8)*

## Saga: a stack of things to undo

Some operations span services that share no database. A [saga](https://microservices.io/patterns/data/saga.html) runs them as a sequence of local transactions and undoes the finished ones with compensating transactions when a step fails. The Orchestrator is the variant with a central coordinator:

```java
public record Step(String name, Runnable action, Runnable compensation) {
}

// Simplified: state lives in memory; a real saga persists it (Temporal, Camunda) to survive a crash
public boolean run(List<Step> steps) {
    var completed = new ArrayDeque<Step>();
    for (Step step : steps) {
        try {
            step.action().run();
            completed.push(step);
        } catch (RuntimeException failure) {
            completed.forEach(done -> done.compensation().run());
            return false;
        }
    }
    return true;
}
```

`ArrayDeque.push` adds at the head and `forEach` starts from the head, so compensation runs last to first with no index arithmetic. In the test, flight and hotel succeed, the payment is declined, and the log reads `do flight`, `do hotel`, `undo hotel`, `undo flight`.

The step that failed isn't compensated, because it never reached `completed`. That's right for a declined card. It's wrong for a call that timed out after the other side had done the work, so in real code a timeout needs its own handling, such as asking the provider what happened.

A compensation that throws is the other gap. The exception leaves `run` and the remaining compensations never execute. Together with the in-memory state, that's why I'd use a workflow engine such as Temporal or Camunda once money is involved. No engine gives you isolation, though: other transactions can see the hotel booked before the saga undoes it.

## Publish/Subscribe: one failure stays with one subscriber

A [Publish-Subscribe Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/PublishSubscribeChannel.html) delivers a copy of an event to each receiver. The Multiplier implements `Broker` itself, so a producer can't tell whether it talks to one consumer or five:

```java
public void subscribe(Broker subscriber) {
    subscribers.add(subscriber);
}

@Override
public void publish(Message message) {
    for (Broker subscriber : subscribers) {
        try {
            subscriber.publish(message);
        } catch (RuntimeException failure) {
            deadLetters.publish(message);
        }
    }
}
```

The `try` sits inside the loop. Move it outside and a broken email service would silence every subscriber registered after it. In the test, billing and loyalty each get the message, email throws, and one copy lands in the dead letters.

What that copy doesn't say is which subscriber failed. A real [dead letter channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html) entry needs the subscriber and the cause, or a replay would send the message to services that already handled it. Delivery here is also synchronous, so a slow subscriber delays the rest. A broker gives each one its own queue or consumer group.

## Content-Based Router: a default for what you don't know

The Navigator is the shortest of the eight classes, and I'd still write a test for it:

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

The value is in `getOrDefault`. With a plain `get` and a null check, a new message type disappears and no log line mentions it. Here it goes to a channel where somebody can find it.

`defenseNavigatorRoutesByTypeAndKeepsTheUnknown` pins that behavior.

Because `Navigator` and `Multiplier` implement `Broker`, and a method reference such as `list::add` satisfies it, they nest. A route can point to a multiplier, and the relay can publish to a navigator. `Map.copyOf` makes the routing table immutable, so a change goes through a new object instead of a concurrent modification. The Enterprise Integration Patterns page on the [Content-Based Router](https://www.enterpriseintegrationpatterns.com/patterns/messaging/ContentBasedRouter.html) warns that the router can become a point of frequent maintenance. A map keyed by type stays readable. Once business conditions creep into it, the router owns decisions that belong to the services.

## Message Translator: let the compiler track versions

The first order contract had a plain amount, in euros by convention. The second uses minor units and a currency. The Translator turns both into one internal `Order`:

```java
public sealed interface OrderPlaced {
}
public record OrderPlacedV1(String orderId, BigDecimal amount) implements OrderPlaced {
}
public record OrderPlacedV2(String orderId, long amountMinor, String currency) implements OrderPlaced {
}
public record Order(String id, BigDecimal amount, String currency) {
}

// Simplified: two decimal places for every currency; use Currency.getDefaultFractionDigits for JPY and friends
public Order translate(OrderPlaced event) {
    return switch (event) {
        case OrderPlacedV1(var id, var amount) -> new Order(id, amount, "EUR");
        case OrderPlacedV2(var id, var minor, var currency) ->
                new Order(id, BigDecimal.valueOf(minor, 2), currency);
    };
}
```

(I dropped the Javadoc and blank lines between the records.) `OrderPlaced` is sealed, and the `switch` has no `default`. Add an `OrderPlacedV3` and this method stops compiling until somebody decides what it means. A `default` branch would trade that compile error for a runtime surprise. The [record patterns](https://openjdk.org/jeps/440) also take the events apart in the case label, so the mapping needs no accessor calls.

`BigDecimal.valueOf(minor, 2)` reads 4990 as 49.90. The test compares whole `Order` records, and `BigDecimal.equals` includes the scale, so 49.9 would fail against 49.90. The two decimal places are a shortcut that breaks for currencies such as the yen.

The compiler can only check shape. If a producer keeps the field name and changes its meaning, every version still compiles. You need contract tests and a conversation with the other team for that one.

## Which language features helped

Most of this would work on an older Java version. Besides record patterns, three features remove code I'd otherwise have to review:

| Feature | Final since | Where it helps |
| --- | --- | --- |
| [Sealed types](https://openjdk.org/jeps/409) | Java 17 | Contract versions the compiler can enumerate |
| [Pattern matching for switch](https://openjdk.org/jeps/441) | Java 21 | No `instanceof` chain and no `default` |
| [Unnamed variables](https://openjdk.org/jeps/456) | Java 22 | `_ -> new TreeMap<>()` says the key is unused |

To run it all you need Java 25 and Maven:

```bash
cd examples/battles && mvn -B verify
```

The module has 21 tests in 7 classes. They verify logic, and say nothing about throughput or about how a specific broker behaves.

## Where it doesn't pay off

I wouldn't put these classes in production as they are. Apache Camel and Spring Integration already ship routers, resequencers and idempotent consumers, with persistence and monitoring you'd otherwise build. The small versions are good for learning, for design discussions and for checking what a framework option really does.

The patterns also have a cost each. An outbox adds latency and a table to clean up. Deduplication rows grow until you expire them, and the expiry has to be longer than the oldest message you might replay. Skip the saga when every step writes to the same database, because a plain commit already gives you all or nothing. Skip events when the caller has to wait for the result anyway.

Four things are missing here. The API gateway, the message queue and event-driven architecture as a whole need real infrastructure to mean anything. And I haven't tested concurrency, so the claim about two threads in the Deduplicator rests on the primary key and no test proves it.

## Conclusion

In most of these classes one line carries the pattern: publish before mark, claim inside the transaction, breaker inside retry, `try` inside the loop. When you review a framework configuration or a colleague's consumer, that's the line to look for. Pick the pattern that answers a failure you've actually had, and add the next one when the first shows its cost.

Which of these eight do you run today, and could you point to the test that proves it works?

## References

- [Transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html) and [Saga](https://microservices.io/patterns/data/saga.html), microservices.io
- [Enterprise Integration Patterns, messaging patterns catalog](https://www.enterpriseintegrationpatterns.com/patterns/messaging/toc.html)
- [Transient fault handling](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults), Azure Architecture Center
- [INSERT](https://www.postgresql.org/docs/current/sql-insert.html), PostgreSQL documentation
- OpenJDK: [JEP 409](https://openjdk.org/jeps/409), [JEP 440](https://openjdk.org/jeps/440), [JEP 441](https://openjdk.org/jeps/441), [JEP 456](https://openjdk.org/jeps/456)

## About the author

Wallace Espindola is a Solution Architect focused on Java, Spring Boot, cloud-native and distributed systems.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
