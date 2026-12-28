# Testing duplicates, lost events and retry storms in Java 25

![Banner with the words Test the attack over teal and purple light waves](banner.png)

**By Wallace Espindola, Solution Architect**

**TL;DR:** Write integration failures as tests in pairs: an attack test that reproduces the damage, then a defense test that proves the pattern stops it. Add a limit test for what the pattern can't do, then break the code to see whether the suite notices.

## Abstract

Duplicate deliveries, lost events and retry storms are hard to reproduce by hand because each depends on a failure at one particular moment. This article shows how to place that failure with JUnit 5, Java lambdas and an in-memory H2 database, without a broker or containers. It walks through seven test classes, explains the choice of assertions, and finishes with a check of the tests themselves: ten deliberate defects, seven caught and three missed. Readers should know JUnit and basic messaging.

## The happy path test proves very little

A typical test for a payment consumer sends one message and expects one charge. It passes, and it would also pass if the consumer had no protection at all against a second delivery. The test says nothing about the case that costs money.

I prefer to start from the damage. In the [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains) repository, most failure modes have a villain's name, seven test classes cover all but two of them, and nearly all test names start with one of three prefixes:

- `attack`: plain code without the pattern. The assertion states the damage, such as two charges.
- `defense`: the same event against the pattern class. The assertion states the correct result.
- `limit`: a case the pattern doesn't solve. The assertion records it, so nobody has to rediscover it.

An attack test is green when the bug is present. That feels backwards at first, but it shows that the scenario is real. Without it, a green defense test might only mean that your simulated failure never happened.

The pattern classes themselves are the subject of a companion article on the heroes, so here I only explain what a test needs from them.

## Where to inject the failure

Every class under test receives its unreliable neighbor as a functional interface or as plain data. That gives the test a place to fail on purpose:

![Four rows linking an injected failure to a class and an outcome: a broker lambda to OutboxWarden and deliveries, an effect lambda to Deduplicator and rows in charges, a supplier to CircuitGuardian and call count, a list of messages to GuardianOfOrder and released messages](diagrams/test-seams.png)

*Figure 1. Each test controls one input and asserts something visible from outside the class.*

No mocking library is involved. A lambda that throws is shorter than a stubbed mock, and it can do something first and throw afterwards, which matters in the crash test below.

The database is real, though. The rollback behavior is what I want to verify, and a mocked `Connection` would only repeat my own assumptions. The helper class creates a new H2 instance per test:

```java
static Database database() {
    var h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    return new Database(h2);
}

static int count(Database database, String table) {
    return database.inTransaction(connection -> {
        try (var rows = connection.createStatement().executeQuery("SELECT COUNT(*) FROM " + table)) {
            rows.next();
            return rows.getInt(1);
        }
    });
}
```

The random database name isolates the tests from each other, and `DB_CLOSE_DELAY=-1` keeps the data alive between connections. `count` concatenates a table name into SQL (Structured Query Language), which is fine for a constant in a test and nowhere else.

## Lost events: fail between two writes

The Double Dealer is the dual write: the code saves to the database, then publishes, and only the first one happens. The attack needs a broker that is down:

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

The order was saved and nothing was sent. The two assertions on state matter more than the `assertThrows`, because in production the exception ends up in a log while the order stays without its event.

The defense uses the same broken broker, then a working one:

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

The second `OutboxWarden` is a new object on purpose. It plays the restarted process, so the test would fail if the pending event lived in a field instead of the outbox table.

Then comes the limit. The [transactional outbox description](https://microservices.io/patterns/data/transactional-outbox.html) says the relay might publish a message more than once if it crashes after publishing and before recording it. Here is that crash:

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

![Sequence diagram: OutboxWarden reads an event with id X, the broker lambda adds it to the delivered list and throws, so the row is never marked. A second relay reads the same event and delivers it again with the same id](diagrams/crash-window.png)

*Figure 2. The lambda delivers and then throws, which puts the failure between publishing and marking.*

The final assertion is the one I'd keep if I had to pick. Two deliveries are acceptable only if they carry the same id, since that id is all the consumer has to recognize a repeat.

## Duplicates: deliver twice, then fail once

The Duplicator is duplicate processing. The attack calls a small `charge` method twice with the same message and counts two rows. The defense looks like this:

```java
@Test
void defenseRedeliveryChargesOnce() {
    var billing = new Deduplicator(database, "billing");

    assertTrue(billing.handle(payment, DuplicatorTest::charge));
    assertFalse(billing.handle(payment, DuplicatorTest::charge));

    assertEquals(1, Lab.count(database, "charges"));
}

@Test
void defenseFailedChargeCanBeRetried() {
    var billing = new Deduplicator(database, "billing");
    assertThrows(IllegalStateException.class, () -> billing.handle(payment, (_, _) -> {
        throw new IllegalStateException("card service down");
    }));

    assertTrue(billing.handle(payment, DuplicatorTest::charge));
    assertEquals(1, Lab.count(database, "charges"));
}
```

The first test is the obvious one. The second finds the subtle bug, an implementation that records the message id, fails to charge, and then rejects the redelivery as already processed. The customer never pays, and the consumer reports nothing unusual. Any deduplication code deserves this test, whatever store it uses.

I assert the boolean and the row count in both. The return value is what the class claims, and the row count is what happened.

A third defense test runs the same message through consumers named `billing` and `loyalty` and expects both to process it. It protects the composite key. Someone who simplifies the primary key to `message_id` alone would make billing hide events from loyalty.

These tests prove the guarantee for effects in the same database. An external payment call would need the provider's idempotency key and a different test, against the provider's sandbox.

## Retry storms: count the calls

A Retry Storm is uncontrolled retries, and it often feeds The Cascade, the cascading failure where one slow service takes its callers down. You don't need load to test it. You need a counter in the failing service:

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

Two nested layers are enough for the attack, for example a client library that retries inside a service that also retries:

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

100 requests times 3 times 3 is 900 calls to a service that is already failing. Nobody wrote "nine attempts" anywhere, which is why this gets through code review. Microsoft's [transient fault guidance](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) tells you to avoid duplicated layers of retry code, and also describes a retry budget, a cap on total retries across all requests.

The defense runs the same 100 requests through a circuit breaker with one retry layer:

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

Every caller gets the fallback, and the service sees 10 calls. The number is exact because the breaker's window is 10 calls and all of them fail. I chose `assertEquals(10, ...)` over "fewer than 900" for a reason that shows up later in this article: the exact count catches a wrong nesting order that a loose bound would accept.

These are counts from a deterministic test. They tell you about the retry policy and nothing about latency or capacity.

![Electrical cabinet with a row of white contactors, colored wires and a line of circuit breakers below](images/switch-box.jpg)

*Photo by [mostafa mahmoudi](https://unsplash.com/@mostafa_mahmoudi24) on [Unsplash](https://unsplash.com/photos/47jO5Y8nsYo)*

## Late events: arrival order is test data

The Sequence Breaker, out-of-order events, needs no threads and no timing. Arrival order is the order of a list. In the attack, applying cancelled, placed, paid as they come leaves the order as `OrderPaid`, so a cancelled order is alive again. The defense feeds a resequencer the same list plus one repeat:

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

@Test
void limitOneMissingMessageBlocksTheRest() {
    var guardian = new GuardianOfOrder();
    guardian.accept(PLACED);

    assertEquals(List.of(), guardian.accept(CANCELLED));
}
```

Comparing the whole list is stricter than checking the last status. It fails if a message is lost, repeated or released early. The limit test is as short as the problem: version 2 never arrives, so version 3 waits, and the class has no timeout.

## Changed contracts and unknown types

The Schema Shifter is the breaking contract change. The dangerous kind parses without an error, so an `assertThrows` can't describe it. The attack test asserts the wrong number instead:

```java
@Test
void attackSameNumberNewMeaningIsWrongByAFactorOfOneHundred() {
    var event = new OrderPlacedV2("order-1", 4990, "EUR");

    var readWithTheOldContract = BigDecimal.valueOf(event.amountMinor());

    assertEquals(new BigDecimal("4990"), readWithTheOldContract);
}

@Test
void defenseBothVersionsBecomeTheSameOrder() {
    var translator = new Translator();
    var expected = new Order("order-1", new BigDecimal("49.90"), "EUR");

    assertEquals(expected, translator.translate(new OrderPlacedV1("order-1", new BigDecimal("49.90"))));
    assertEquals(expected, translator.translate(new OrderPlacedV2("order-1", 4990, "EUR")));
}
```

An amount of 49.90 becomes 4990 because the field moved to minor units. The defense translates both versions and compares them with one expected `Order`. Records give you `equals` for free, so a field added later joins the comparison automatically.

The Message Devourer is message loss, here through a router that has no route. The attack asserts that a refund request appears nowhere, neither in billing nor in the dead letters. The defense expects it in the [dead letter channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html):

```java
@Test
void defenseNavigatorRoutesByTypeAndKeepsTheUnknown() {
    var navigator = new Navigator(Map.of("OrderPlaced", billing::add), deadLetters::add);

    navigator.publish(placed);
    navigator.publish(Lab.message("m-2", "RefundRequested", 2));

    assertEquals(1, billing.size());
    assertEquals("RefundRequested", deadLetters.getFirst().type());
}
```

The same class covers The Spaghetti King, point-to-point integration spaghetti. One message goes to three subscribers, the middle one throws, and the test expects billing and loyalty to have their copy. Putting the failing subscriber in the middle is deliberate. If it were last, an implementation that stops at the first failure would pass.

## Partial failure: assert the sequence

A saga that undoes its steps in the wrong order can still end with the right totals, so I assert a log:

```java
private Step step(String name) {
    return new Step(name, () -> log.add("do " + name), () -> log.add("undo " + name));
}

@Test
void defenseDeclinedPaymentCompensatesInReverseOrder() {
    var payment = new Step("payment", () -> {
        throw new IllegalStateException("card declined");
    }, () -> log.add("undo payment"));

    assertFalse(new Orchestrator().run(List.of(step("flight"), step("hotel"), payment)));

    assertEquals(List.of("do flight", "do hotel", "undo hotel", "undo flight"), log);
}
```

The list equality covers three rules at once. Both finished steps are undone, the last one goes first, and the declined payment isn't undone because it never happened.

## Breaking the code to test the tests

So 21 tests in 7 classes pass. That says the code and the tests agree, which is weaker than it sounds. A better question is what the suite would catch. The table shows ten deliberate defects, applied one at a time to a copy of the module, with all the tests run after each:

| Deliberate defect | Result |
| --- | --- |
| Relay marks the row before publishing | Caught, event lost |
| Message id committed before the effect | Caught, retry refused |
| Breaker placed outside the retry | Caught, 30 calls instead of 10 |
| Compensation runs first to last | Caught, wrong log |
| Router drops unknown types | Caught, no dead letter |
| Subscriber failure stops the loop | Caught, exception escapes |
| Minor units read without decimals | Caught, 4990 instead of 49.90 |
| Outbox row written in a second transaction | Caught, 1 order instead of 0 |
| Retry no longer ignores an open breaker | **Missed** |
| Resequencer keeps stale messages in its buffer | **Missed** |

The second transaction is the defect I'd worry about most, because it brings the dual write back, and only one test catches it. `defenseRolledBackOrderLeavesNoEvent` sounds like the right one, but it places the same order twice, and the second attempt fails on the primary key of `orders` before the code reaches the outbox insert. It stays green. `defenseFailedOutboxInsertLeavesNoOrder` makes the second write fail instead: it drops the `outbox` table, calls `place`, expects an exception and counts zero orders. When a pattern joins two writes, test a failure in each of them.

The two misses are about cost. With the retry change, the service still gets 10 calls, but callers wait through backoff for a breaker that has already refused them. The stale message never comes out of the resequencer, but it stays in memory. An assertion on output can't see either one. If those costs matter to you, assert on them directly, for example by counting rejected calls in the breaker's metrics.

This is mutation testing by hand. Tools can automate it. For a module this small, ten edits chosen with the failure modes in mind are enough to show where to look.

## Where these tests don't pay off

In-memory tests verify your logic and can't tell you how your broker behaves. Acknowledgement settings, partition rebalancing and redelivery timing need a real one, in a container or a test environment. H2 isn't your production database either, and constraint errors and locking are where I'd expect differences. Run the deduplication tests against the real engine.

Some gaps are specific to this suite:

- No test uses two threads, so concurrent duplicates are untested.
- The breaker waits 30 seconds before it tries again, and no test follows it to half-open and back to closed.
- "Crash" means an exception. A killed process skips `catch` and `finally` blocks, and only a separate process can show that.

Two villains have no test at all. Dr. Tight Coupling, direct dependencies between systems, and Lord Distributed Monolith, services that must be released together, are properties of the design and the release process. A dependency rule or your deployment history will tell you more about them than JUnit.

And skip the exercise for operations that are naturally idempotent. Setting a status to the same value twice needs no attack test.

## Conclusion

Start with one consumer that moves money. Write the attack test, watch it pass, then point the same scenario at your real code and see which number comes back. After that, add the version where the effect fails once, because that's the one most likely to surprise you. When both are green, break the code on purpose and check that the suite complains.

Which failure in your system would you have trouble reproducing in a test today?

## References

- [Transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html), microservices.io
- [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html), Enterprise Integration Patterns
- [Dead Letter Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html), Enterprise Integration Patterns
- [Resequencer](https://www.enterpriseintegrationpatterns.com/patterns/messaging/Resequencer.html), Enterprise Integration Patterns
- [Saga](https://microservices.io/patterns/data/saga.html), microservices.io
- [Transient fault handling](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults), Azure Architecture Center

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
