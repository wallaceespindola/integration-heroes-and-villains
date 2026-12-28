---
title: "Break your integration on purpose: villains as attack tests"
published: false
description: "Reproduce double charges, lost events, retry storms and out-of-order messages in small Java tests, then add the fix and watch the numbers change."
tags: java, testing, microservices, distributedsystems
---

![Abstract red and amber banner with crossing light trails and the words "Break it first"](banner.png)

**TL;DR:** Reproduce an integration failure in a small test before you fix it. This article does it for four of them in Java 25: duplicate delivery, dual writes, retry storms and out-of-order events. Six more villains get a symptom and a countermeasure.

A customer writes in: charged twice for one order. You open the consumer code and it looks fine. The unit tests are green, because every one of them delivers the message exactly once.

That's the usual shape of an integration bug. The code is right for the sequence of events its author had in mind, and production supplied another one. You can stare at the handler for an hour, or you can write a test that calls it twice.

I prefer the second option, so I collected ten of these failure modes, gave each a villain name, and reproduced the ones that fit in a unit test. The code is in [this repo](https://github.com/wallaceespindola/integration-heroes-and-villains), under `examples/battles`. No broker or container is needed. (The patterns that fight back, the heroes, have their own part of this series.)

## Attack, defense, limit

The test names follow a convention. A test starting with `attack` reproduces the damage and asserts the wrong result: two charges, zero events. It's green when the bug is there. A `defense` test runs the same scenario with the fix. Two start with `limit` and pin down what the fix doesn't cover.

If you'd like to see red first, which I recommend, change the assertion in an attack test to the result you wanted. `assertEquals(1, ...)` on the double charge fails straight away. That failing test is the one to write in your own codebase.

```bash
git clone https://github.com/wallaceespindola/integration-heroes-and-villains.git
cd integration-heroes-and-villains/examples/battles
mvn test -Dtest=DuplicatorTest
```

It builds with Maven on Java 25. Drop the `-Dtest` part and you run all 21 tests.

You usually meet a villain through its symptom, so start there:

![Triage diagram from symptom to villain to countermeasure: charged twice leads to The Duplicator and an idempotent consumer, order saved with nothing downstream to The Double Dealer and a transactional outbox, a cancelled order active again to The Sequence Breaker and ordering by key or a resequencer, one slow service slowing everything to The Cascade and Retry Storm and a timeout, breaker and limited retry, and services that must be released together to Lord Distributed Monolith and redrawn boundaries](diagrams/symptom-triage.png)

## "Customer charged twice"

This is The Duplicator (duplicate message processing). A consumer charges the card, crashes before it acknowledges the message, and the broker delivers it again. Nobody did anything wrong.

The attack is a loop that runs twice:

```java
@Test
void attackRedeliveryChargesTwice() {
    for (int delivery = 0; delivery < 2; delivery++) {
        database.inTransaction(connection -> {
            charge(connection, payment);
            return null;
        });
    }

    assertEquals(2, Lab.count(database, "charges"));
}
```

Each delivery is a clean, committed transaction. That's why the transaction alone doesn't save you. The defense wraps the same `charge` method in a consumer that records the message id:

```java
@Test
void defenseRedeliveryChargesOnce() {
    var billing = new Deduplicator(database, "billing");

    assertTrue(billing.handle(payment, DuplicatorTest::charge));
    assertFalse(billing.handle(payment, DuplicatorTest::charge));

    assertEquals(1, Lab.count(database, "charges"));
}
```

The id and the charge commit together, so a repeated id is skipped and a failed charge can still be retried. In the pattern catalog this is an [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html).

Watch the boundary, though. The test charges by inserting a row in the same database. If your charge is an HTTP call to a card provider, rolling back your transaction doesn't un-charge the card. Send the provider an idempotency key, and write a test that proves you send the same key on both deliveries.

## "The order is there, but nothing happened"

The order row exists. The warehouse never heard of it. Meet The Double Dealer (dual writes): the code commits to the database, then publishes to the broker, and something fails in between.

```java
@Test
void attackOrderIsSavedButTheEventIsLost() {
    Broker brokenBroker = _ -> {
        throw new IllegalStateException("broker down");
    };

    database.inTransaction(connection -> {
        OrderService.insertOrder(connection, "order-1", AMOUNT);
        return null;
    });
    assertThrows(IllegalStateException.class, () -> brokenBroker.publish(Lab.message("m-1", "OrderPlaced", 1)));

    assertEquals(1, Lab.count(database, "orders"));
    assertEquals(0, delivered.size());
}
```

One order, zero events. Swapping the two calls doesn't help, because then you can announce an order that never commits. The [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html) stores the event in the same transaction as the order, and a separate relay sends it:

```java
@Test
void defenseEventWaitsInTheOutboxUntilTheBrokerIsBack() {
    new OrderService(database).place("order-1", AMOUNT);
    var down = new OutboxWarden(database, _ -> {
        throw new IllegalStateException("broker down");
    });
    assertThrows(IllegalStateException.class, down::relay);

    new OutboxWarden(database, delivered::add).relay();

    assertEquals(1, delivered.size());
    assertEquals("order-1", delivered.getFirst().orderId());
}
```

The first relay fails and the event stays in the table. The second one delivers it. There's a catch, and the same class has a test for it:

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

So fixing the lost event brings The Duplicator back. The id is the same both times, which is exactly what the consumer from the previous section needs. I'd ship those two fixes together.

![A finger tipping the first in a long row of white dominoes standing on a wooden table](images/domino-push.jpg)

*Photo by [Bradyn Trollip](https://unsplash.com/@bradyn) on [Unsplash](https://unsplash.com/photos/pxVOztBa6mY)*

## "One service is slow and everything is slow"

Two villains work as a team here. The Cascade (cascading failure) spreads one service's trouble to its callers. Retry Storm (uncontrolled retries) makes the trouble bigger, and it usually starts with good intentions: the HTTP client retries three times, and so does the service method that calls it.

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

`REQUESTS` is 100. Two layers with three attempts each make nine calls per request, and the service that's already failing receives 900. Each layer looks reasonable in its own code review.

The defense uses one retry layer with backoff and jitter, and a circuit breaker around every attempt:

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

The breaker looks at a window of 10 calls and opens at a 50% failure rate. All 10 fail, it opens, and the remaining requests get the fallback without touching the service. Those are exact counts from a deterministic test. They aren't a benchmark, and your traffic will give you other numbers.

Microsoft's [guidance on transient faults](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) advises against duplicated layers of retry code in most cases, and recommends jitter so clients don't retry in sync. The first of those is easy to check: search your codebase and your client configuration for retry settings on the same call path.

What this test leaves out is slowness. The fake service fails immediately, while a real one may hang and hold your threads. A breaker needs a timeout next to it for that.

## "The cancelled order is active again"

The Sequence Breaker (out-of-order events) needs only three messages. The order was placed, paid and then cancelled, but the cancellation arrives first:

```java
@Test
void attackLateEventBringsACancelledOrderBackToLife() {
    var applied = List.of(CANCELLED, PLACED, PAID);

    assertEquals("OrderPaid", lastStatus(applied));
}
```

A consumer where the last message wins now believes the order is paid. Someone ships it. The defense buffers early messages and releases them by version number:

```java
@Test
void defenseEventsAreReleasedInOrder() {
    var guardian = new GuardianOfOrder();
    var applied = new ArrayList<Message>();
    for (Message message : List.of(CANCELLED, PLACED, PAID, PLACED)) {
        applied.addAll(guardian.accept(message));
    }

    assertEquals(List.of(PLACED, PAID, CANCELLED), applied);
    assertEquals("OrderCancelled", lastStatus(applied));
}
```

The extra `PLACED` at the end is a stale repeat, and it's dropped. This only works because the producer puts a version in every message. If yours doesn't, that's the first change to make.

A resequencer can also get stuck:

```java
@Test
void limitOneMissingMessageBlocksTheRest() {
    var guardian = new GuardianOfOrder();
    guardian.accept(PLACED);

    assertEquals(List.of(), guardian.accept(CANCELLED));
}
```

Version 2 never arrives, so version 3 waits forever. The class in the repo has no timeout and keeps its buffer in memory, and a comment in the source says so. On Kafka I'd first try using the order id as the partition key, since order is guaranteed within a partition. That may be all you need.

## The other villains

Two more have an attack test in the repo. For The Spaghetti King there's only a defense test, `defenseNewSubscriberNeedsNoProducerChange`. The last two are about how the system is organized, and I don't know how to put that in a unit test.

**The Message Devourer (message loss)** swallows an event without a trace. In `MessageDevourerTest` a `RefundRequested` message reaches a router that has no route for it, and a null check drops it. Sending unknown types to a [dead-letter channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html) keeps the evidence. Messages can get lost in the broker or the consumer too, so you also need durable storage and acknowledgements.

**The Schema Shifter (breaking contract changes)** changes what a field means. `SchemaShifterTest` reads 4990 minor units with the old contract and gets 4,990.00 where the order was 49.90. Version the contract and run contract tests, knowing that a change of meaning with the same syntax can still get past them.

**The Spaghetti King (point-to-point integration)** is the diagram nobody can draw anymore, because each new need added one more direct link. A broker with routing gives the links one home. The routing rules then need an owner, or they become the next tangle.

**Dr. Tight Coupling (tight coupling)** shows up when a change in one service forces changes in others. Count how many services you touch to add one consumer. Events reduce that number, although everyone still depends on the event's schema.

**Lord Distributed Monolith (distributed monolith)** has separate services that must be released together. Look at your last few releases: if the same group always ships at once, the boundaries are in the wrong place. Adding events won't move them.

## Write your own attack test

The recipe is short enough to try on one consumer this week:

1. Pick one symptom you've seen or fear, and name the event order that causes it.
2. Find the seam. In these examples it's the `Broker` interface, a single method that a test can replace with a list or a lambda that throws.
3. Reproduce the sequence: deliver twice, throw between two writes, or shuffle the messages.
4. Assert the result you want and watch it fail.
5. Add the fix, then write the `limit` test for what the fix doesn't cover.

Don't skip step 5. It's where the outbox test found the duplicate.

## Where it doesn't pay off

These tests are cheap because they're small, and small tests miss things. They run on one thread with an in-memory H2 database and no network. They won't tell you about consumer rebalancing, broker settings, lock contention or a breaker threshold that suits your traffic. For that you need integration tests against the real broker and some load.

I also wouldn't write ten attack tests for a system with one database and two services. If a handler sets a status to a fixed value, processing it twice is harmless already, and the test would only prove it. Start with the failure that would cost you money or an apology.

## Wrapping up

An integration bug is often a sequence of events nobody tested. Once you can write the sequence down as a test, the discussion about the fix gets shorter, and the test stays behind to stop the bug from coming back. Expect the fix to have its own failure mode, and give that one a test too.

Which failure would you reproduce first in your system, and what makes it hard to put in a test? Tell me in the comments.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights? Check out my GitHub, LinkedIn, and Speaker Deck.

Happy coding!

Wallace Espindola, Solution Architect

- GitHub: <https://github.com/wallaceespindola/>
- LinkedIn: <https://www.linkedin.com/in/wallaceespindola/>
- Speaker Deck: <https://speakerdeck.com/wallacese>
