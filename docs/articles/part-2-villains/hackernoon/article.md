---
title: "Your dashboard is green and the customer paid twice"
platform: HackerNoon
author: Wallace Espindola
description: "Every service is healthy and the data is still wrong. A checkout story with Java tests for double charges and lost events, plus eight more villains."
tldr: "Health checks tell you that components work, and integration bugs live between components. A made-up checkout shows a double charge and a lost event with every light green, with Java tests that reproduce both and the fixes that stop them."
tags: [distributed-systems, microservices, software-architecture, idempotency, event-driven-architecture, observability, java, debugging]
category: Software Engineering
original: yes
---

# Your dashboard is green and the customer paid twice

![Dark violet background with glowing lilac ribbons of light crossing at a bright point, and the words Paid twice on the left](banner.png)

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** Health checks tell you that components work, and integration bugs live between components. A made-up checkout shows a double charge and a lost event with every light green, with Java tests that reproduce both and the fixes that stop them.

Picture this. It's 4:40 on a Friday and support forwards you a screenshot. A customer bought one pair of headphones for 49.90 and has two charges for 49.90 on their card.

You open the dashboard. The order service is green, billing is green and the broker is so green it's practically a houseplant. Error rate is flat, latency is fine and there's been no deploy since Wednesday. By every number you collect, this is a great day.

Then a second ticket lands. Different customer, order confirmed, card fine, and the warehouse has never heard of them.

The shop is fictional, but both bugs are real enough to run. They're in the [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains) repo as JUnit tests on Java 25, with an in-memory database and no broker to install. The repo gives each failure mode a comic-book villain, which makes them easier to remember at 4:40 on a Friday. (The patterns that fight them are the heroes, and they have a story of their own.)

## Ticket one: everyone did their job

Follow the headphones. Billing receives `OrderPlaced`, charges the card and then crashes before it can acknowledge the message. The broker sees no acknowledgement, so it delivers the message again. Billing restarts, finds a perfectly good message and charges the card.

Look for the broken part in there. The broker did what it's supposed to do with an unacknowledged message. Billing processed what it was given. The restart was quick, so the health check barely blinked.

This villain is **The Duplicator**, also known as duplicate message processing. The test needs a loop and no imagination:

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

That test passes, which is the unsettling bit. Both transactions succeeded, so there's no exception for your error rate to count.

You can't configure this away, either. The [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) page from Enterprise Integration Patterns warns that a receiver may get a message more than once even when the sender sent it once. So the receiver has to cope.

## The fix is a consumer with a memory

The repo's `Deduplicator` stores the message id in the same transaction as the charge. If the id is already there, it skips the work:

```java
    @Test
    void defenseRedeliveryChargesOnce() {
        var billing = new Deduplicator(database, "billing");

        assertTrue(billing.handle(payment, DuplicatorTest::charge));
        assertFalse(billing.handle(payment, DuplicatorTest::charge));

        assertEquals(1, Lab.count(database, "charges"));
    }
```

"Same transaction" is carrying the whole thing. Save the id first in its own transaction, and a crash before the charge means the customer never pays. Save it afterwards, and you're back to ticket one. Another test in that class fails the first charge on purpose and checks that the retry still works, because the id and the charge roll back together.

There's fine print, and our headphones are in it. In the test, a charge is a row in the same database. A real card provider is somebody else's system, and your transaction doesn't reach it. For that call you need the provider's idempotency key, so that *they* recognize the second attempt.

![One person holds a payment card against a small white card reader held by another person, above a dark workbench with leather tools](images/card-payment.jpg)

*Photo by [Nathan Dumlao](https://unsplash.com/@nate_dumlao) on [Unsplash](https://unsplash.com/photos/lvWw_G8tKsk)*

## Ticket two: the order nobody shipped

The second customer met **The Double Dealer**, the dual write. The order service saves the order and then publishes an event. Those are two systems with a gap in the middle, and the gap is where the process died:

![Sequence diagram of a dual write. The order service inserts and commits the order in the orders database, then tries to publish OrderPlaced to the broker and fails because the process dies or the broker is down. The warehouse never hears about the order](diagrams/dual-write-loss.png)

You've seen this code. You may have approved this code. It's `save()` followed by `publish()`, and it works every time you demo it. Here's what it does on a bad day, from `DoubleDealerTest`:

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

One order, zero events. Here you at least get an exception. If the process dies in the gap, there may be nobody left to log one.

Swapping the two lines doesn't help. Publish first, and a failed commit gives you an event for an order that doesn't exist, so the warehouse ships headphones to a ghost.

The usual way out is a [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html): write the event into a table in the same transaction as the order, and let a separate relay publish it. If the broker is down, the row waits.

## The plot twist: fix two causes bug one

Watch what happens when the relay publishes the event and crashes before marking the row as published:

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

Two deliveries. You fixed the missing shipment and re-hired The Duplicator.

The last assertion saves you: both copies carry the same message id, so a consumer with a memory drops the second one. That's why I'd treat the two fixes as one piece of work. Ship the outbox alone on Friday and ticket one comes back on Monday.

## Eight more villains your dashboard likes

The headphones needed two villains. The repo has ten, and the others are just as good at looking healthy:

| Villain | Failure mode | What the dashboard says | What's going on |
| --- | --- | --- | --- |
| The Message Devourer | Message loss | No errors | An unknown message type was silently dropped |
| The Sequence Breaker | Out-of-order events | All events processed | A cancelled order is "paid" again |
| The Schema Shifter | Breaking contract change | Valid number received | 49.90 is now read as 4,990.00 |
| Retry Storm | Uncontrolled retries | Traffic is up, nice | 100 requests became 900 calls |
| The Cascade | Cascading failure | Red everywhere, at last | One slow service took its callers with it |
| Dr. Tight Coupling | Tight coupling | All green | One change needs edits in several systems |
| Lord Distributed Monolith | Distributed monolith | Many healthy services | They only work if you deploy them together |
| The Spaghetti King | Point-to-point spaghetti | Every link is up | Nobody can say what all the links do |

The first four have attack tests in the repo, and the 900 is a count from one of them (three immediate attempts in two layers, against a service that always fails). Lord Distributed Monolith has no test, because you can't unit-test a release calendar.

When a ticket like ours lands, start from the symptom and work toward the villain:

![Triage flowchart from symptom to villain to fix. Customer charged twice: The Duplicator, idempotent consumer. Order saved but nothing downstream: The Double Dealer, transactional outbox. Cancelled order active again: The Sequence Breaker, order by key or resequencer. One slow service makes everything slow: The Cascade and Retry Storm, timeout, breaker and limited retry. Services must be released together: Lord Distributed Monolith, redraw the service boundaries](diagrams/symptom-triage.png)

## Teach the dashboard to ask rude questions

I don't think more infrastructure metrics would catch either ticket. CPU has no opinion on how many times someone paid for headphones. I'd add a few checks that compare what one system believes with what the next one believes:

1. Count orders with more than one charge. The healthy number is zero.
2. Count orders older than a few minutes with no shipment request.
3. Track the age of the oldest unpublished outbox row. A growing age means the relay is stuck, however green it looks.
4. Alert on anything that reaches the dead-letter queue, and give that queue an owner with a name.

These are queries on a schedule. They're dull, and they'd have beaten the support ticket.

## Where this is overkill

Everything here costs something. The deduplication table grows, so ids have to expire, and a duplicate that shows up after the expiry gets through. The outbox adds a relay to run and some delay before the event goes out.

So skip it where the stakes are low. If losing an occasional "user viewed product" event is fine, publish it and move on. If an operation is naturally idempotent, like setting a status to "shipped", a repeat does no harm and there's nothing to remember. And if the order and the charge record live in one database with no broker involved, one local transaction covers both.

I'd start with money and stock, because those are the bugs customers find for you.

## Wrapping up

Both customers were let down by healthy software. The double charge came from a redelivery that billing didn't recognize, and the missing order from a crash between two writes. An idempotent consumer and an outbox fix them, as long as you ship both, and a couple of cross-system checks tell you when something slips through anyway.

If you ran "orders with more than one charge" against production right now, are you sure it would come back empty?

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
