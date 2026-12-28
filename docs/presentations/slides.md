---
marp: true
theme: default
paginate: true
size: 16:9
footer: 'Integration Heroes and Villains'
style: |
  @import url('https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&family=JetBrains+Mono:wght@400;500&display=swap');
  :root {
    --ink: #0b1530; --text: #1e293b; --muted: #64748b; --line: #e2e8f0;
    --teal: #14b8a6; --teal-dark: #0f766e; --teal-soft: #ecfdf9; --indigo: #6366f1;
  }
  section {
    font-family: 'Inter', 'Helvetica Neue', Arial, sans-serif;
    font-size: 26px; line-height: 1.5; color: var(--text);
    padding: 64px 80px 70px;
    background:
      radial-gradient(circle at 100% 0%, rgba(20, 184, 166, 0.10), transparent 32%),
      radial-gradient(circle at 0% 100%, rgba(99, 102, 241, 0.08), transparent 30%),
      #f8fafc;
    justify-content: flex-start;
  }
  h1 {
    position: relative; font-size: 44px; font-weight: 800; letter-spacing: -0.02em;
    color: var(--ink); margin: 0 0 26px; padding-top: 22px;
  }
  h1::before {
    content: ''; position: absolute; top: 0; left: 0; width: 72px; height: 6px; border-radius: 3px;
    background: linear-gradient(90deg, var(--teal), var(--indigo));
  }
  h2 { color: var(--ink); }
  strong { color: var(--teal-dark); font-weight: 700; }
  a { color: var(--teal-dark); text-decoration: none; }
  ul { list-style: none; padding-left: 0; margin: 0 0 18px; }
  ul > li { position: relative; padding-left: 34px; margin: 10px 0; }
  ul > li::before {
    content: ''; position: absolute; left: 4px; top: 0.55em; width: 12px; height: 12px; border-radius: 3px;
    background: linear-gradient(135deg, var(--teal), var(--indigo));
  }
  ol { list-style: none; counter-reset: step; padding-left: 0; margin: 0; }
  ol > li { counter-increment: step; position: relative; padding-left: 52px; margin: 9px 0; font-size: 24px; }
  ol > li::before {
    content: counter(step); position: absolute; left: 0; top: 2px; width: 34px; height: 34px; border-radius: 50%;
    background: var(--ink); color: #fff; font-size: 17px; font-weight: 700; text-align: center; line-height: 34px;
  }
  ul + p, ol + p, table + p {
    margin-top: 18px; padding: 16px 24px; border-left: 6px solid var(--teal); border-radius: 0 14px 14px 0;
    background: var(--teal-soft); color: var(--ink); font-weight: 500;
  }
  code {
    font-family: 'JetBrains Mono', Menlo, Consolas, monospace; font-size: 0.86em; font-variant-ligatures: none;
    background: #e6f7f4; color: var(--teal-dark); padding: 2px 8px; border-radius: 6px;
  }
  pre {
    background: #0f172a; border-radius: 16px; padding: 18px 26px; margin: 0;
    box-shadow: 0 18px 40px -18px rgba(15, 23, 42, 0.55); font-size: 0.52em; line-height: 1.45;
  }
  pre code { background: none; color: #e2e8f0; padding: 0; font-size: 1em; }
  pre + p { margin-top: 10px; font-size: 18px; color: var(--muted); }
  pre + p code { background: none; color: var(--muted); padding: 0; }
  .hljs-keyword, .hljs-built_in { color: #c4b5fd; }
  .hljs-title, .hljs-title.function_ { color: #5eead4; }
  .hljs-string { color: #fcd34d; }
  .hljs-comment { color: #94a3b8; font-style: italic; }
  .hljs-type, .hljs-class { color: #7dd3fc; }
  .hljs-literal, .hljs-number { color: #fda4af; }
  .hljs-variable, .hljs-params { color: #bae6fd; }
  table {
    display: table; border-collapse: separate; border-spacing: 0; width: 100%; font-size: 19px;
    border-radius: 14px; overflow: hidden; box-shadow: 0 10px 30px -18px rgba(15, 23, 42, 0.45);
  }
  th { background: var(--ink); color: #fff; font-weight: 600; text-align: left; padding: 7px 20px; border: none; }
  td { background: #fff; padding: 5px 20px; border: none; border-bottom: 1px solid var(--line); }
  tr:nth-child(even) td { background: #f1f5f9; }
  td:first-child { font-weight: 600; color: var(--ink); }
  footer { left: 80px; bottom: 26px; font-size: 15px; color: var(--muted); letter-spacing: 0.04em; }
  section::after {
    right: 64px; bottom: 22px; font-size: 15px; font-weight: 600; color: #fff;
    background: var(--ink); border-radius: 999px; padding: 4px 14px;
  }
  section.diagram p { text-align: center; }
  section.diagram img {
    background: #fff; border-radius: 18px; padding: 18px;
    box-shadow: 0 18px 40px -20px rgba(15, 23, 42, 0.45);
  }
  section.diagram p:last-child:not(:has(img)) {
    margin-top: 22px; font-size: 24px; color: var(--ink);
  }
  section.lead {
    justify-content: center; padding: 80px 110px;
    color: #e2e8f0;
    background:
      radial-gradient(circle at 85% 15%, rgba(45, 212, 191, 0.35), transparent 40%),
      radial-gradient(circle at 5% 95%, rgba(99, 102, 241, 0.45), transparent 45%),
      linear-gradient(135deg, #0b1530 0%, #111c44 60%, #1e1b4b 100%);
  }
  section.lead h1 {
    font-size: 76px; line-height: 1.08; margin-bottom: 18px; padding-top: 30px;
    color: #ffffff;
  }
  section.lead h1::before { width: 96px; height: 8px; border-radius: 4px; }
  section.lead h2 { color: #cbd5e1; font-size: 34px; font-weight: 500; margin: 0 0 46px; }
  section.lead p { color: #cbd5e1; font-size: 23px; margin: 4px 0; }
  section.lead strong { color: #fff; }
  section.lead a { color: #5eead4; }
---

<!-- _class: lead -->
<!-- _footer: '' -->
<!-- _paginate: false -->

# Integration Heroes and Villains

## Ten patterns, ten failure modes and the tests that show both

**Wallace Espindola**
Solution Architect

<wallace.espindola@gmail.com>
linkedin.com/in/wallaceespindola | github.com/wallaceespindola

<!--
Welcome. This talk has two halves. First the heroes: ten integration patterns. Then the villains: ten ways distributed systems fail.
The names are a memory aid. The content is technical, and most battles are tests you can run.
-->

---

# The happy path is the easy part

- A customer places an order, and **five systems** need to know
- Every arrow between them can be slow, duplicated, lost or late
- Patterns answer specific failures, and **each one has a cost**
- Picking a pattern without naming the failure is guessing

So we give each pattern a character with a power and a weakness.

<!--
The order example runs through the whole talk. It is an example, not a customer story.
The point of the characters: it is easier to discuss a weakness when it has a name.
-->

---

<!-- _class: lead -->
<!-- _footer: '' -->

# Part 1: the heroes

## Ten patterns, what each does and what it costs

<!--
First half. For each hero: the pattern, the power, the weakness.
-->

---

<!-- _class: diagram -->

# Where each hero stands

![h:430](diagrams/hero-map.png)

<!--
Read it top to bottom: edge, producer, transit, consumer.
Position matters. An outbox protects the producer. It does nothing for the consumer.
-->

---

# At the edge and in transit

| Hero | Pattern | Power | Weakness |
| --- | --- | --- | --- |
| The Gatekeeper | API Gateway | One entrance, access control | Can become a bottleneck |
| The Event Master | Event-Driven Architecture | Producers don't know consumers | Eventual consistency |
| The Multiplier | Publish/Subscribe | One message, many readers | Hard to trace end to end |
| The Messenger | Message Queue | Buffers work, decouples in time | Backlogs and delays |
| The Navigator | Content-Based Router | Routes by content | Rules pile up in one place |

<!--
The Multiplier, The Messenger and The Navigator come from the Enterprise Integration Patterns catalog.
The gateway and event-driven architecture come from a different tradition, so don't call them EIPs.
-->

---

# Inside the services

| Hero | Pattern | Power | Weakness |
| --- | --- | --- | --- |
| The Orchestrator | Saga | Compensates finished steps | No isolation between sagas |
| The Outbox Warden | Transactional Outbox | Event saved with the data | Can deliver twice |
| The Translator | Message Translator | One internal model | Meaning can still differ |
| The Deduplicator | Idempotent Consumer | Same message, one effect | Needs a stable id and storage |
| The Circuit Guardian | Circuit Breaker | Stops calling what fails | Wrong thresholds hurt |

<!--
Notice how one hero's weakness is another hero's reason to exist. The outbox can deliver twice, so it needs the idempotent consumer.
-->

---

# Adding a subscriber without touching the producer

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

`Multiplier.java`: one failing subscriber doesn't stop the others.

<!--
The producer publishes a fact. Billing, loyalty and email subscribe.
In the test, the email subscriber fails. Billing and loyalty still get the message, and the failed copy goes to dead letters.
-->

---

# Two contracts, one internal model

```java
public Order translate(OrderPlaced event) {
    return switch (event) {
        case OrderPlacedV1(var id, var amount) -> new Order(id, amount, "EUR");
        case OrderPlacedV2(var id, var minor, var currency) ->
                new Order(id, BigDecimal.valueOf(minor, 2), currency);
    };
}
```

`Translator.java`: a sealed interface makes the compiler ask about version three.

<!--
Record patterns and a sealed interface. When someone adds OrderPlacedV3, this switch stops compiling until it is handled.
-->

---

<!-- _class: diagram -->

# The pair that belongs together

![h:430](diagrams/outbox-to-consumer.png)

<!--
The relay publishes first and marks second. A crash in between causes a duplicate, never a loss.
The consumer stores the message id and the charge in one transaction, so the duplicate is skipped.
At-least-once delivery with idempotent processing. Not exactly-once delivery.
-->

---

# The Deduplicator in one method

```java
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

`Deduplicator.java`: the id and the effect commit together, or neither does.

<!--
If the effect fails, the id rolls back too, so the message can be retried.
Limit: this covers effects in the same database. A call to an external card provider needs that provider's idempotency key.
-->

---

# Which hero first?

1. Start from a failure you have, or can clearly foresee
2. Producers that write and publish: **outbox**
3. Consumers of anything redelivered: **idempotent consumer**
4. Calls to slow dependencies: **timeout, then circuit breaker**
5. Add routing, sagas and more only when the flow asks for it

One database and one team? A local transaction is the cheapest hero of all.

<!--
This order is my opinion. The reasoning: lost and duplicated business events are harder to repair afterwards than a slow page.
-->

---

<!-- _class: lead -->
<!-- _footer: '' -->

# Part 2: the villains

## Ten failure modes, how to spot them and what stops them

<!--
Second half. Same system, seen from the other side.
-->

---

<!-- _class: diagram -->

# Where the villains hide

![h:430](diagrams/villain-map.png)

<!--
Same layout as the hero map, so you can compare the two.
Lord Distributed Monolith is at the bottom because it is a property of the whole system, not of one link.
-->

---

# Producer and transit

| Villain | Failure mode | What stops it |
| --- | --- | --- |
| Dr. Tight Coupling | Direct dependencies | Events, publish/subscribe |
| The Double Dealer | Dual writes | Transactional outbox |
| The Message Devourer | Message loss | Durable storage, acks, dead letters |
| The Sequence Breaker | Out-of-order events | Order by key, resequencer |
| The Spaghetti King | Point-to-point links | Broker and routing |
| The Schema Shifter | Breaking contracts | Versioning, contract tests, translator |

<!--
Several of these need more than one countermeasure. The outbox alone does not protect the broker or the consumer.
-->

---

# Consumer and whole system

| Villain | Failure mode | What stops it |
| --- | --- | --- |
| The Duplicator | Duplicate processing | Idempotent consumer |
| Retry Storm | Uncontrolled retries | Backoff, jitter, limits, breaker |
| The Cascade | Cascading failure | Timeouts, breaker, bulkheads |
| Lord Distributed Monolith | Lockstep releases | Better service boundaries |

No library fixes the last one. It is a design problem.

<!--
If two services must always be released together, they are one service with a network in the middle.
-->

---

<!-- _class: diagram -->

# The Double Dealer at work

![h:430](diagrams/dual-write-loss.png)

<!--
The order commits. The publish fails. Nobody downstream hears about it, and nothing in the database looks wrong.
The test asserts exactly that: one order, zero events.
-->

---

# How 100 requests become 900

```java
for (int request = 0; request < REQUESTS; request++) {
    try {
        retryThreeTimes(() -> retryThreeTimes(this::failingService));
    } catch (IllegalStateException expected) {
        // every request fails anyway
    }
}

assertEquals(900, hits.get());
```

`RetryStormTest.java`: two layers, three attempts each. With one retry layer and a breaker, the same 100 requests make 10 calls.

<!--
Three times three is nine attempts per request. Each team sees only its own three.
With the Circuit Guardian: ten failing calls fill the window, the breaker opens, and the other requests get the fallback.
These are counts from a deterministic test, not a benchmark.
-->

---

<!-- _class: diagram -->

# What the breaker does

![w:1060](diagrams/breaker-states.png)

The fallback is a product decision. "Bestsellers" is fine for recommendations, not for a payment.

<!--
Closed, open, half-open. In the example: window of ten calls, fifty percent threshold, thirty seconds open.
Those are example values. Tune them against your own traffic.
-->

---

# The late event

- Order cancelled, placed, paid: applied as they arrive, the order ends up **paid**
- The Guardian of Order holds early messages and releases **1, 2, 3**
- The cost: one missing message **blocks everything behind it**
- Often cheaper: partition by order id, or ignore stale versions

Global ordering is expensive, and you rarely need it.

<!--
All three points are tests in SequenceBreakerTest, including the limit.
Kafka guarantees order within a partition, not across a topic.
-->

---

<!-- _class: diagram -->

# Start from the symptom

![w:1000](diagrams/symptom-triage.png)

<!--
This is the slide to take home. Start on the second row, with what you see in production or in a support ticket.
-->

---

# Write the attack as a test

- `attack...` reproduces the failure **without** the pattern
- `defense...` runs the same scenario **with** it
- `limit...` pins what the pattern **doesn't** solve
- No broker needed: the examples run on Java 25 and in-memory H2

Then deliver one of your own messages twice in a test environment and see what happens.

<!--
Twenty-one tests in seven classes. The limit tests matter most: they stop people from expecting too much from a pattern.
-->

---

# Wrapping up

- Every pattern has a weakness. **Say it when you propose the pattern**
- Heroes work in pairs: outbox with idempotent consumer, retry with breaker
- Most villains are ordinary design decisions meeting a bad day
- Start from the failure you have, not from the pattern you like

Which villain lives in your system today?

<!--
Give people a moment with the last question. It usually starts the Q and A.
-->

---

<!-- _class: lead -->
<!-- _footer: '' -->
<!-- _paginate: false -->

# Thank you

## Code, docs, diagrams and slides

[github.com/wallaceespindola/integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains)

**Wallace Espindola**, Solution Architect
linkedin.com/in/wallaceespindola | speakerdeck.com/wallacese

<!--
Everything is in one repository, for both parts.
-->
