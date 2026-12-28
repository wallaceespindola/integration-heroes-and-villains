---
title: "How the outbox and the idempotent consumer work together"
platform: Hashnode
author: Wallace Espindola
subtitle: "Inside a small Java 25 outbox relay and a deduplicating consumer: the order of operations, the crash window and the tests that pin each one"
description: "How a transactional outbox and an idempotent consumer fit together in Java 25, with the crash window, the message id and the tests that pin them."
tags: [java, microservices, distributed-systems, databases, software-architecture]
---

![Dark banner with pink and blue light ribbons crossing at a bright point, with the words Outbox meets inbox](banner.png)

# How the outbox and the idempotent consumer work together

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** A transactional outbox keeps events from being lost, and pays for it with duplicates. An idempotent consumer absorbs those duplicates, as long as the message id was fixed when the event was recorded. This article follows one id through both.

An order service has two jobs when a customer checks out. It saves the order in its own database, and it tells billing that the order exists. The first job is a database commit and the second is a call to a broker, and no transaction covers both.

I wrote the two patterns that deal with this as small Java 25 classes in [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains), a repo where each integration pattern is a comic character with a power and a weakness. This article needs two of the ten heroes: The Outbox Warden (Transactional Outbox) and The Deduplicator (Idempotent Consumer). The other eight sit this one out, and a companion article covers the villains, the failure modes these patterns exist for.

The code uses plain JDBC on in-memory H2. The broker is a one-method interface, so a test can replace it with a list or with a lambda that throws. I go through the design in the order a message travels, and where a test pins a choice, I show it. You won't find a production relay or a Kafka setup here.

## The gap after the commit

Without an outbox, the service commits the order and then publishes. If the broker is down at that moment, or the process dies in between, the order is there and nobody else ever hears about it. The repo reproduces that with a broker that always throws:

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

The order is there and the event isn't. Publishing before the commit only moves the problem: if the commit then fails, billing has an event for an order that was never saved. The write to the database and the write to the broker can always disagree, whichever goes first.

## The event becomes a row, and gets its id there

The [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html) removes the second system from the critical moment. The service writes the event to a table next to the order, in the same local transaction, and a separate relay publishes it later. Here is the whole of `OrderService.place`:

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

The order service never sees a `Broker`. It can take orders while the broker is down, because all it needs is its own database.

The detail I'd check first in a review is `UUID.randomUUID()`, or rather where it is called. The message id is generated once, inside the transaction, and stored in the outbox row. Every later attempt to publish reads that same id back. If the relay generated an id at publish time, each attempt would look like a new message to the consumer, and the second half of this design would have nothing to compare.

Atomicity also has to hold in the other direction. An order that rolls back must not leave an event behind, and this test pins it by placing the same order id twice:

```java
    @Test
    void defenseRolledBackOrderLeavesNoEvent() {
        var orders = new OrderService(database);
        orders.place("order-1", AMOUNT);
        assertThrows(IllegalStateException.class, () -> orders.place("order-1", AMOUNT));

        assertEquals(1, Lab.count(database, "outbox"));
    }
```

If someone moves `insertOutbox` into its own transaction ahead of the order insert, the count becomes 2 and the test goes red.

That test has a blind spot. Move the outbox insert into a second transaction *after* the order commits and it stays green, because the duplicate order fails before the outbox insert runs. A separate test, `defenseFailedOutboxInsertLeavesNoOrder`, covers that side: it drops the `outbox` table so the second write fails, and checks that no order was saved.

## Publish first, mark second

The relay is a short loop. This is the method that does the work, trimmed from `OutboxWarden`:

```java
    public int relay() {
        List<Pending> batch = database.inTransaction(OutboxWarden::unpublished);
        for (Pending pending : batch) {
            broker.publish(pending.message());
            database.inTransaction(connection -> markPublished(connection, pending.seq()));
        }
        return batch.size();
    }
```

The two lines in the loop body decide the delivery guarantee. Publishing and marking touch two systems, so a crash can always land between them, and the order of the lines decides what that crash costs:

- Mark first, then publish: a crash in between leaves a row that says "published" for an event nobody received. The event is lost.
- Publish first, then mark: a crash in between leaves a row that says "unpublished" for an event that did go out. The next run sends it again.

I picked the second, because a duplicate can be recognized downstream and a missing event can't. So the gap from the first section is still there. The outbox moved it to a place where falling into it is recoverable.

The batch is read in one transaction that ends before the first publish, so a slow broker doesn't keep a database transaction open. Each row is then marked in its own small transaction. If message 40 of a batch fails, the first 39 stay marked and the next run starts at 40.

The query behind `unpublished` matters as well. Here it is, trimmed to the statement itself:

```sql
                SELECT seq, message_id, type, order_id, version, payload
                FROM outbox WHERE published = FALSE ORDER BY seq FETCH FIRST 100 ROWS ONLY
```

It filters on a flag. You could drop that column and only remember the last `seq` you published, but `seq` is assigned when a row is inserted, and rows become visible when their transaction commits, so row 7 can show up after row 8 has already gone out. A relay that only looks past 8 would never see it. With the flag, row 7 is late and still gets published. (That also means `ORDER BY seq` is a best effort at ordering when several transactions write at once.)

Here is the recovery the design was built for, a relay that fails and a second one that runs when the broker is back:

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

Swap the two lines inside the loop and this test fails, because the first relay would have marked the row before the broker refused it.

![A row of mismatched red, green and gray mailboxes on posts along a dry roadside](images/mailboxes.jpg)

*Photo by [Daan Verhoost](https://unsplash.com/@daanverhoost) on [Unsplash](https://unsplash.com/photos/v7f4ONPp6e8)*

## The duplicate is part of the contract

The microservices.io page says it directly: the relay "might publish a message more than once", for example by crashing after publishing and before recording that it did. The repo has a test for that exact moment. Its broker accepts the message and then throws:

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

I prefixed it with `limit` because it documents a cost. The first assertion says that two copies arrive, and the second says that they carry the same id. That second assertion is the handshake between the two patterns: the outbox promises at-least-once delivery with a stable id, and the consumer needs nothing more than that.

This is the full path, crash included:

![Sequence diagram: the order service inserts the order and an outbox row in one transaction; The Outbox Warden publishes message m-1 and crashes before marking it, then restarts and publishes m-1 again; The Deduplicator in billing records the id and the charge in one transaction, then skips the duplicate](diagrams/outbox-to-consumer.png)

## Remembering an id and charging, in one commit

On the consumer side, the Enterprise Integration Patterns catalog calls this an [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) and lists two ways to build one: remove duplicates explicitly, or define the message so that repeating it is harmless. A charge isn't harmless to repeat, so The Deduplicator takes the first route. Its core, from `Deduplicator`:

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

`firstTime` doesn't look the id up before inserting it. With a `SELECT` followed by an `INSERT`, two copies handled at the same time can both find nothing and both go on to charge. Here the insert is the check, and the primary key on `(consumer, message_id)` lets only one of them commit.

The `Effect` receives the same `Connection` that recorded the id. That's how the id and the charge end up in one transaction, the same trick the order service played with its outbox row. The two failure cases it avoids mirror the ones in the relay. If you commit the id first and crash before charging, the redelivery is skipped and the customer is never billed. If you charge first and crash before recording the id, the redelivery charges again.

One test covers the plain redelivery, where the second `handle` returns `false` and the `charges` table has one row. A second one covers a first attempt that fails:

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

The exception rolls back the id along with everything else, so the retry counts as a first time. A consumer that commits the id first, in its own transaction, passes the redelivery test and fails this one.

The `consumer` column is there because one event can have several readers. Billing and loyalty both receive `m-1`, and billing having seen it says nothing about loyalty. Without that column, two consumers sharing the table would silence each other, and `defenseEachConsumerHasItsOwnMemory` checks that they don't.

## Take one away

I find the dependency easiest to see by removing each half:

| Producer | Consumer | Failure in the wrong moment |
| --- | --- | --- |
| Commit, then publish | Plain | The event can be lost, and a redelivery charges twice |
| Outbox | Plain | Nothing recorded is lost, but a relay crash charges twice |
| Commit, then publish | Deduplicating | Redeliveries are safe, but the lost event is still lost |
| Outbox | Deduplicating | The event arrives at least once and is charged once |

The second row is the one I'd watch for. Adding an outbox to a system with plain consumers closes the loss and opens a new source of duplicates. The third row fails for a simpler reason: a consumer can't deduplicate a message it never got.

I avoid calling the last row "exactly once delivery". Delivery is still at least once, and the processing is idempotent within one database. No single test in the repo runs the whole chain, either. The outbox test ends with two messages sharing an id, and the `DuplicatorTest` starts from a message delivered twice.

## Where the pair stops helping

The one-transaction argument only covers effects in the consumer's own database. The `charge` in the tests inserts a row. A real card provider won't roll back with your transaction, so that call needs the provider's own idempotency key, and the message id is a good candidate for it.

The id also only identifies the message. If a customer clicks twice and your API creates two orders, you get two outbox rows with two ids, and both are charged correctly. That duplicate has to be stopped at the API.

Then there's what I left simple on purpose:

- **One relay:** two instances of `OutboxWarden` would read the same rows and publish both copies. The comment in the class points to `SELECT ... FOR UPDATE SKIP LOCKED` or change data capture for that case.
- **A stuck event:** an event the broker always rejects makes `relay()` throw at the same row every time, and everything behind it waits. A real relay needs a retry limit and a place to park that row.
- **Tables that grow:** neither `outbox` nor `processed_message` is ever cleaned. Processed ids must outlive the longest possible redelivery, including a manual replay, or an old copy passes as new.
- **One database engine:** The tests run on H2 only. Continuing a transaction after a failed insert is something to check on your own database before you copy `firstTime`.

And sometimes you don't need any of it. If losing an occasional event is acceptable, publish after the commit and move on. If the consumer's operation is naturally idempotent, such as setting a status to a fixed value, the extra table buys you nothing. The outbox also adds latency, because an event waits for the next relay run.

## Wrapping up

The producer commits the order and the event together, with an id that never changes. The relay publishes before it marks, so a crash costs a duplicate and never the event. The consumer commits the id and the effect together, so it can skip that duplicate safely. Clone the repo, run `make test`, then swap the two lines in the `relay()` loop and see which tests complain.

How long do you keep processed message ids in your consumers, and how did you arrive at that number? I'd like to hear in the comments.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
