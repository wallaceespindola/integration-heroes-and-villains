---
title: "Meet ten integration patterns, seven with tests you can run"
published: false
description: "A hands-on tour of ten integration patterns in plain Java 25. Four get a full walkthrough with code and tests, and every one comes with its weakness."
tags: java, architecture, microservices, testing
---

![Abstract purple banner with crossing light trails and the words "Meet the heroes"](banner.png)

**TL;DR:** Ten integration patterns, each paired with a superhero name and a weakness. Seven of them have small Java 25 classes and JUnit tests you can run without a broker. This article walks through four and shows where each one stops helping.

Say you work on an order platform. An order comes in, billing charges for it, the warehouse ships it and somebody in marketing wants loyalty points added by next month. On a whiteboard that's four boxes and three arrows.

The arrows are where the work is. A message can arrive twice, or arrive in a format the reader has never seen, or go to a service that's down. There are well-known patterns for each case, but a definition and a box diagram rarely tell you what the pattern does when something breaks.

So I wrote the patterns as small Java classes and put tests around them. They're in [the companion repo](https://github.com/wallaceespindola/integration-heroes-and-villains), under `examples/battles`. I also gave each pattern a superhero name, because "The Deduplicator" sticks in my head better than "Idempotent Consumer", and because a hero without a weakness is a boring hero. The weakness is the half of a pattern I'd want to hear about in a design review.

This article covers the heroes. A second part covers the villains, the ten failure modes they fight.

## Run it first

You need Java 25 and Maven. Docker and a broker aren't involved:

```bash
git clone https://github.com/wallaceespindola/integration-heroes-and-villains.git
cd integration-heroes-and-villains
make test
```

That runs 20 JUnit tests in 7 classes, with H2 as an in-memory database. The broker is this interface:

```java
@FunctionalInterface
public interface Broker {
    void publish(Message message);
}
```

In a test, `billing::add` on an `ArrayList` is a perfectly good broker. A lambda that throws is a broker having a bad day. That keeps the examples about the pattern, and it also means they tell you nothing about Kafka or RabbitMQ configuration.

Everything on the wire is one record:

```java
public record Message(String id, String type, String orderId, long version, String payload) {
}
```

Two fields matter later. The `id` stays the same when a message is redelivered, and `version` orders the messages of one order.

Here's where the ten heroes sit between the edge, the producer, the wire and the consumer:

![Map of the ten heroes in four zones: The Gatekeeper at the edge, The Outbox Warden and The Orchestrator inside the producer, The Event Master, The Multiplier, The Navigator and The Messenger in transit, and The Translator, The Deduplicator and The Circuit Guardian inside the consumer](diagrams/hero-map.png)

## The Multiplier: publish/subscribe

Marketing wants those loyalty points. If the order service calls billing, stock and email directly, a fourth call means changing and redeploying the order service. The Multiplier (publish/subscribe, or [Publish-Subscribe Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/toc.html) in the Enterprise Integration Patterns catalog) gives each subscriber its own copy instead:

```java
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

The `catch` is there for the subscriber that fails. The test puts a broken email service between billing and loyalty:

```java
@Test
void defenseNewSubscriberNeedsNoProducerChange() {
    var multiplier = new Multiplier(deadLetters::add);
    multiplier.subscribe(billing::add);
    multiplier.subscribe(_ -> {
        throw new IllegalStateException("email service down");
    });
    multiplier.subscribe(loyalty::add);

    multiplier.publish(placed);

    assertEquals(1, billing.size());
    assertEquals(1, loyalty.size());
    assertEquals(1, deadLetters.size());
}
```

Billing and loyalty both get the order, and the copy meant for email is kept in dead letters. Remove the `try` and loyalty gets nothing, because the exception ends the loop before its turn.

**Weakness:** tracing. Once one message fans out to several subscribers, "what happened to order-1?" has several answers in several logs. I'd want a correlation id in every message before the second subscriber shows up.

## The Navigator: content-based router

The Navigator looks at a message and picks its destination. In this version the content it looks at is the type, and the whole decision fits on one line:

```java
@Override
public void publish(Message message) {
    routes.getOrDefault(message.type(), deadLetters).publish(message);
}
```

The second argument of `getOrDefault` is the part worth copying. With a plain `routes.get(type)` and a null check, a message type nobody planned for disappears and no error is logged. Here it goes to a [Dead Letter Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html), which is where messaging systems put what they can't or shouldn't deliver:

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

A dead-letter list only helps if somebody reads it. Put an alert on it the same day you create it.

**Weakness:** the rules grow. A map from type to destination is easy to review. Add conditions on amount, country and customer tier, and the router turns into a central place where every team's business logic meets, which is the tangle you were trying to get rid of.

## The Translator: message translator

Suppose the order event changes. Version 1 carries a plain `amount`, in euros because everybody knew it was euros. Version 2 carries minor units and an explicit currency. The Translator turns both into one internal model, so the rest of the service never sees the difference:

```java
public Order translate(OrderPlaced event) {
    return switch (event) {
        case OrderPlacedV1(var id, var amount) -> new Order(id, amount, "EUR");
        case OrderPlacedV2(var id, var minor, var currency) ->
                new Order(id, BigDecimal.valueOf(minor, 2), currency);
    };
}
```

`OrderPlaced` is a sealed interface, so adding an `OrderPlacedV3` without handling it here is a compile error. I like that a lot more than finding out from a consumer log.

```java
@Test
void defenseBothVersionsBecomeTheSameOrder() {
    var translator = new Translator();
    var expected = new Order("order-1", new BigDecimal("49.90"), "EUR");

    assertEquals(expected, translator.translate(new OrderPlacedV1("order-1", new BigDecimal("49.90"))));
    assertEquals(expected, translator.translate(new OrderPlacedV2("order-1", 4990, "EUR")));
}
```

The class assumes two decimal places for every currency, which is wrong for the Japanese yen. A comment in the source says so and points at `Currency.getDefaultFractionDigits`.

**Weakness:** meaning. The Translator can only convert what somebody told it about. If a producer keeps the field name and type but starts sending the amount without tax, the code compiles, this test passes and the totals are wrong. Contract tests between the teams help here.

![Workshop wall with wood planes, chisels, files and screwdrivers hanging in ordered rows, with saws and mallets on the left](images/workshop-tools.jpg)

*Photo by [Barn Images](https://unsplash.com/@barnimages) on [Unsplash](https://unsplash.com/photos/t5YUoHW6zRo)*

## The Deduplicator: idempotent consumer

A receiver can get the same message more than once even when the sender sent it once. The Enterprise Integration Patterns catalog says so in the first line of [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html), the pattern behind The Deduplicator. If the message means "charge the customer", the second copy is expensive.

The fix is to remember the message id, and to do it in the same transaction as the charge:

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

`firstTime` inserts the consumer name and the message id into a table where the two form the primary key. A second insert violates the key and the method returns false. There's no "select, then insert" step for two threads to race through.

The obvious test delivers the message twice and counts one charge. This is the one I find more useful:

```java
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

If the id were committed before the charge, a failed charge would be marked as done and the retry would be skipped. The customer gets the goods for free. With one transaction, the id rolls back along with the charge and the retry goes through.

**Weakness:** scope and state. The guarantee holds because the charge is a row in the same database. A call to an external card provider can't be rolled back, so there you need the provider's own idempotency key. The table also grows forever until you decide how long to remember ids, and that has to be longer than the oldest redelivery you expect.

## Three more heroes with tests in the repo

These have classes and tests too. Each deserves more space than I can give it here, so take this as directions to the file.

**The Outbox Warden (transactional outbox)** saves the event in the same transaction as the order, and a relay publishes it afterwards. If the broker is down, the event waits. The relay can crash after publishing and before marking the row, and then it publishes again. The [pattern page on microservices.io](https://microservices.io/patterns/data/transactional-outbox.html) lists the same issue and concludes that consumers must be idempotent. So if you adopt the Warden, budget for the Deduplicator as well. See `OutboxWarden` and `DoubleDealerTest`.

**The Circuit Guardian (circuit breaker)** stops calling a service that keeps failing and returns a fallback. It wraps Resilience4j with a window of 10 calls and a 50% failure threshold. In `RetryStormTest`, 100 requests to a dead service produce 10 calls before the breaker opens. Its weakness is those two numbers: they suit a test, and a wrong threshold either opens on noise or never opens.

**The Orchestrator (saga)** runs steps in order and compensates the finished ones when a later step fails. `PartialFailureTest` books a flight and a hotel, declines the payment, then checks that the hotel is undone before the flight. A saga has [no isolation](https://microservices.io/patterns/data/saga.html), so other transactions can see the booking before it's undone. The class keeps its state in memory, and a real one has to persist it to survive a crash.

## Three heroes without a test

I left these out of the code on purpose. A unit test for them would mostly be testing my mock.

- **The Gatekeeper (API gateway)** is the single entrance that handles routing and access control. It can become a bottleneck, and it attracts business logic that belongs in the services.
- **The Messenger (message queue)** holds work until a consumer is ready, so both sides don't have to be up at once. When consumers are slower than producers for long enough, you get a backlog and late deliveries.
- **The Event Master (event-driven architecture)** lets services react to facts they didn't ask for. You pay with eventual consistency and more moving parts to operate. Services also stay coupled to the event schema.

## Where it doesn't pay off

Ten patterns in one article can look like a shopping list. I'd start from a failure you have and take one hero for it.

If one database can hold the whole operation, a local transaction beats a saga. When the caller needs the answer now, a direct call with a timeout is simpler than an event. An operation that sets a value to the same thing every time is already idempotent and needs no table of ids. And if losing an occasional event is acceptable, the outbox is a table and a relay you maintain for nothing.

The code has limits as well. The relay assumes a single instance, the saga lives in memory, and all of it runs on H2. Before you copy the Deduplicator, check how your own database driver reports a duplicate key, because the class depends on catching that exception.

## Try it yourself

1. Run `make test` and check that all 21 pass.
2. Open `Multiplier.java`, remove the `try`/`catch` and see which test complains.
3. In `Navigator.java`, swap `deadLetters` for `_ -> { }` and run `MessageDevourerTest`.
4. Pick one consumer in your own system and write the "deliver it twice" test for it.

The fourth one takes the longest and will tell you the most.

## Recap

Seven of the ten heroes fit in a class you can read in a few minutes, and the tests show what each does when something goes wrong. The weaknesses connect them: the outbox can publish twice, so it needs an idempotent consumer, and a router needs somewhere to send what it doesn't recognize.

Which of these patterns do you already run in production, and which weakness did you find out about the hard way? I'd like to hear in the comments.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights? Check out my GitHub, LinkedIn, and Speaker Deck.

Happy coding!

Wallace Espindola, Solution Architect

- GitHub: <https://github.com/wallaceespindola/>
- LinkedIn: <https://www.linkedin.com/in/wallaceespindola/>
- Speaker Deck: <https://speakerdeck.com/wallacese>
