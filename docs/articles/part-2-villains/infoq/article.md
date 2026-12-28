<!--
Meta description: Ten integration failure modes rarely act alone. An analysis of how retries, duplicates, loss and disorder feed each other, and where each fix moves the problem.
Tags: distributed systems, resilience, failure modes, message ordering, idempotency, retries, event-driven architecture
Exclusivity: do not publish this version elsewhere for 4 weeks after InfoQ publishes it.
-->

# How Integration Failures Compound: Ten Failure Modes and Their Interactions

![Banner for an article on ten integration failure modes](banner.jpg)

*By Wallace Espindola, Solution Architect · [wallace.espindola@gmail.com](mailto:wallace.espindola@gmail.com) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/) · [GitHub](https://github.com/wallaceespindola/)*

**TL;DR:** Integration failures feed each other, and the standard fix for one often creates the conditions for the next. Reviewing failure modes in pairs, and ordering the fixes accordingly, finds problems that a one-by-one checklist misses.

## Key Takeaways

- Integration failure modes interact in three ways: one amplifies another, a fix converts one into another, or a safeguard conceals one until much later.
- Retries in two layers multiply, so three attempts in each layer turn 100 failing requests into 900 calls, and the extra load can keep a struggling service from recovering.
- Protection against message loss usually works by sending again, which makes duplicate handling a precondition for outboxes, redelivery and replay.
- Ordering controls trade disorder for blocking, and the rule for skipping a missing message decides whether that block later turns into silent loss.
- Architects can test interactions cheaply by combining two faults in one automated test, because each safeguard may pass its own test and still fail next to another.

## One slow service, four failure modes

Consider a fictional order platform. Billing consumes an `OrderPlaced` message and calls an external card service. One afternoon the card service becomes slow without going down.

Billing's call times out, although the charge went through. Billing retries, and so does the HTTP client underneath it, which adds load to a service that is already behind. Meanwhile the broker has waited too long for an acknowledgement and redelivers the message to a second billing instance, which charges the card again. After several attempts the message is dead-lettered, and billing has no result for an order that was charged more than once. The customer cancels. Hours later an operator replays the dead-lettered message to the topic, and the order view, which applies whatever arrives last, shows the cancelled order as active.

![Sequence diagram: billing retries a slow card service, the broker redelivers to a second instance that charges again, the message is dead-lettered, and a later replay arrives after the cancellation](diagrams/compounding-incident.jpg)

*Figure 1: A fictional incident. The notes with a bold label name the failure mode that begins at that point. The only original fault is the slow card service. All four failure modes come from the reactions to it.*

Every component did what it was configured to do. The retry, the redelivery, the dead-letter queue and the replay are all safeguards. A checklist that asks "do we have retries, do we have a dead-letter queue?" would have passed this design.

The question for an architect is therefore how the safeguards behave together. This article takes ten failure modes and looks at their interactions. The [examples repository](https://github.com/wallaceespindola/integration-heroes-and-villains) reproduces most of them in small Java tests, using comic-book villains as memory aids, and a companion article covers the ten patterns on the other side.

| Failure mode | Name in the repository | What it feeds |
| --- | --- | --- |
| Tight coupling | Dr. Tight Coupling | Cascading failure |
| Uncontrolled retries | Retry Storm | Cascading failure, duplicates |
| Cascading failure | The Cascade | Message loss, more retries |
| Dual writes | The Double Dealer | Message loss, or events for data that was never saved |
| Message loss | The Message Devourer | Gaps in a sequence |
| Duplicate processing | The Duplicator | Wrong totals, stale events applied late |
| Out-of-order events | The Sequence Breaker | Wrong state, blocked orders |
| Breaking contract changes | The Schema Shifter | Dead letters, wrong values, joint releases |
| Point-to-point spaghetti | The Spaghetti King | Tight coupling, unowned retries |
| Distributed monolith | Lord Distributed Monolith | Every change becomes a joint release |

The last column is my own analysis from working through the mechanisms. It is not incident data.

## Amplification: retries turn a fault into an outage

The first kind of interaction is plain multiplication. The repository has a test in which a service always fails and two layers each make three immediate attempts:

```java
retryThreeTimes(() -> retryThreeTimes(this::failingService));
```

With 100 requests, the failing service receives 900 calls. This is a count from a deterministic test, so it says nothing about latency or throughput. The arithmetic matches the example in Azure's [transient fault guidance](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults), where a retry count of three on two components adds up to nine attempts against the target.

The harder part is the feedback. The same guidance describes a cycle in which an application sends more requests to a service that is failing, "which further reduces its ability to recover." Callers wait longer, and their threads and connections stay occupied. The [circuit breaker guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/circuit-breaker) explains how that spreads: blocked requests hold memory, threads and database connections, so unrelated parts of the system that need the same resources can fail too. A retry storm and a cascading failure are two stages of one process, with tight coupling supplying the path.

Point-to-point integration makes this harder to see. When every link carries its own client and its own retry settings, no team can say how many attempts reach the last service in a chain. The multiplication happens in configuration files owned by different people.

A per-request limit does not solve it. If many concurrent requests each retry a few times, the total can still overwhelm the target, which is why the transient fault guidance recommends a retry budget across the whole process as well. A circuit breaker helps from the other direction. In the repository's version of the test, with a breaker placed inside a single retry layer, the same 100 requests produce 10 calls before the breaker opens.

## Conversion: a fix trades one failure for another

The second kind of interaction starts with a correct decision. A team finds a failure mode, applies the documented pattern, and receives a different failure mode in exchange. That is usually a good trade. It becomes a problem when nobody writes down what was received.

![Graph of failure modes in which each arrow is a reaction or a fix that leads to another one: outbox and redelivery lead to duplicates, a breaker fallback or a skipped gap leads to message loss, and translated or jointly released contracts lead to wrong meaning or a distributed monolith](diagrams/fixes-move-the-problem.jpg)

*Figure 2: Where fixes move the problem. Red: the ten failure modes. Amber: residual problems that remain after a fix. Arrow labels name the reaction or the fix. An arrow means "can lead to" under the conditions described in the text.*

### Loss becomes duplication

A dual write saves an order and then publishes an event as two separate operations. If the process fails between them, the order exists and nobody downstream knows. The [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html) removes that gap by storing the message in the same transaction as the order and sending it afterwards. Its documentation lists the consequence under issues: the relay "might publish a message more than once."

The repository pins this down with a test in which the relay fails after publishing and before marking the row as sent. The message is delivered twice, with the same id. The stable id matters most here, because it is the only thing that lets a consumer recognize the second copy.

Brokers make the same trade. At-least-once delivery avoids loss by redelivering whatever was not acknowledged. So the most common protections against loss all produce duplicates, and [idempotent processing](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) has to exist before they are switched on.

### Duplication becomes suppression

Deduplication has its own residue. A consumer that records processed ids skips any message whose id it has seen. Suppose a producer publishes an amount in the wrong unit, the consumer accepts it, and the producer then republishes the corrected event under the same id. The consumer discards the correction as a duplicate. The safeguard has preserved the wrong value.

A correction therefore needs a new id and an explicit meaning, such as an adjustment event. Retention creates a related gap. Azure's [idempotent consumer guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/idempotent-consumer) warns that deleting records too early reopens the window for duplicates, and mentions messages resubmitted from dead-letter queues long after normal redelivery has ended. That was the last step in Figure 1.

### Disorder becomes blocking, then loss

Deduplication does not restore order. A [resequencer](https://www.enterpriseintegrationpatterns.com/patterns/messaging/Resequencer.html) does, by holding early messages until the missing ones arrive. In the repository's version, events arriving as cancelled, placed, paid are released as placed, paid, cancelled. A second test shows the price: when one message is missing, everything after it for that order waits.

Processing by group limits the blocking to one order at a time. Azure's [sequential convoy guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/sequential-convoy) notes that a message that repeatedly fails blocks all later messages in its session, and advises moving it to a dead-letter queue after a set number of attempts.

This is where two sensible policies collide. The first says "after a timeout, skip the gap and continue." The second says "drop events older than the last one applied." Together they mean that a delayed message, once skipped, is discarded when it finally arrives. The repository's resequencer has no timeout, and its source says it needs one. A team that adds the timeout also has to decide what happens to the late event: discard it, reconcile it or raise it to a person.

![Row of upright white dominoes fading out of focus behind the first one](images/domino-row.jpg)

*Photo by [Robert Stump](https://unsplash.com/@stumpie10) on [Unsplash](https://unsplash.com/photos/QQndccmxOA0)*

## Concealment: a safeguard hides the evidence

The third kind of interaction delays discovery. Nothing gets worse immediately, and the signal that would have exposed the fault disappears.

Fallbacks are the clearest case. When a circuit breaker opens on a product page, returning a list of bestsellers in place of recommendations is a reasonable degradation. Put the same structure in a message consumer and it becomes dangerous. If the fallback returns normally, the consumer acknowledges the message, and work that never happened is recorded as done. The breaker stopped the cascade and created a message loss. In a consumer, an open breaker should normally leave the message unacknowledged, pause consumption or park the message somewhere visible.

Dead-letter channels conceal in a different way. The [pattern](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html) gives undeliverable messages a place to go, which is far better than losing them. A router that sends unknown message types there, as the one in the repository does, keeps evidence that a plain lookup would throw away. An unread dead-letter queue still has the same business result as loss, with better documentation.

Contract changes can fail without any signal. In one repository test, an amount of 4990 minor units is read under an old contract as 4,990.00, although the producer meant 49.90. The number parses. No exception is thrown, no message is dead-lettered and no breaker opens. Every technical safeguard in this article is blind to it, because they all react to errors and this is a valid message with the wrong meaning. Schema checks help with structure. Explicit units, currency fields and contract tests help with meaning.

## Structural failures set the conditions

Four of the ten failure modes are different in kind. Tight coupling, point-to-point spaghetti, breaking contract changes and the distributed monolith are properties of the design. They exist on quiet days and determine how far a runtime failure can travel.

They convert into each other as well. Replacing direct calls with events removes the need for both sides to be available at once. It leaves the dependency on the event's structure and meaning. Azure's [choreography guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/choreography) makes the point that a producer changing an event can break consumers that depend on the old schema, and recommends a schema registry with backward-compatible evolution.

If the contract is not managed, the usual reaction is to release producer and consumers together. Do that often enough and the services are independent only on the diagram. The [microservices pattern description](https://microservices.io/patterns/microservices.html) names this risk: tight design-time coupling "which requires time consuming lockstep changes." Events do not repair service boundaries that were drawn in the wrong place, and a distributed monolith that communicates through a broker is harder to debug than one that uses direct calls, since its call graph is no longer in the code.

Routing has a similar exchange. A central router replaces a tangle of links with one set of rules, and those rules can become the new tangle.

## Ordering the fixes

If fixes move problems along known paths, they can be applied in an order that has the next step ready. This is the sequence I would argue for:

1. Set a timeout on every remote call and give each call path one owner for retries. Turn off the other layers. This stops amplification and needs no new infrastructure.
2. Make consumers idempotent, using a key that survives redelivery. Pass that key to external providers too, because a local deduplication table cannot undo a second charge made elsewhere.
3. Add the outbox, and automate redelivery or replay. These all depend on step 2.
4. Put a version on events, and decide per consumer whether stale events are dropped, resequenced or reconciled.
5. Write the replay procedure before it is needed: who reads the dead-letter channel, which consumers receive the replay and what is checked first.

Contract compatibility runs alongside all five. The sequence is a judgment based on the dependencies described here, and a team already losing events may have good reason to start with the outbox and accept duplicates for a while. The point is to make that choice knowingly.

## Testing pairs of failures

A test for each safeguard leaves the interactions uncovered, and the repository has that gap itself. Among its 21 tests, one checks that the outbox delivers twice after a badly timed crash, and another that a consumer charges once when a message is redelivered. No test runs the two together. One test does replay an old message into the resequencer, which drops it, but none combines a skipped gap with a late event, because the resequencer has no timeout yet. I would add those next.

Pairs are a practical unit. Useful combinations include:

- A timeout after the remote side has succeeded, followed by a redelivery
- A relay crash, followed by a consumer restart
- An open breaker while a consumer is processing a message
- A dead-lettered event replayed after a newer event for the same order
- A correction published with a previously used id

None of these needs a production-like environment. In-memory brokers and databases are sufficient for the logic, although lock durations, rebalancing and real timing need the actual broker. Each test should assert the business outcome, such as one charge or a cancelled order, because the technical signals can all look healthy.

Monitoring can follow the same idea. Retry counts, detected duplicates, dead-letter depth and blocked sequences are often on separate dashboards. Shown together against the same timeline, they reveal a chain that no single graph would.

## Limits of this analysis

Not every system needs this depth. In a single application with one database, a local transaction removes most of the ten failure modes, and introducing messaging would add them. Some interactions are also acceptable. A duplicate notification may cost less than the store that would prevent it.

The interactions here come from how the mechanisms are documented and from small tests, and I have no figures for how often each occurs in production. A team's own incident history is a better guide to which arrows in Figure 2 deserve attention first. The list of ten is a selection as well, and leaves out security, capacity planning and clock problems.

Finally, pairwise review has a cost. Ten failure modes give 45 pairs, and most are uninteresting for any given system. Starting from the safeguards already deployed, and asking what each one produces when it works as designed, keeps the exercise short.

## Conclusion

The incident at the start needed no exotic fault. It needed one slow dependency and four safeguards configured by people who were each solving a different problem. Retries added load and charges, and the replay turned a missing result into a wrong order status.

A design review can catch much of this with one extra question per safeguard: when this works exactly as intended, what does it send to the component next to it? If the answer is a duplicate, a gap, a late event or a silent success, the neighbor has to be ready for it.

## References

- Gregor Hohpe and Bobby Woolf, Enterprise Integration Patterns: [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html), [Dead Letter Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html), [Resequencer](https://www.enterpriseintegrationpatterns.com/patterns/messaging/Resequencer.html)
- Chris Richardson, microservices.io: [Transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html), [Microservice architecture](https://microservices.io/patterns/microservices.html)
- Microsoft, Azure Architecture Center: [Transient fault handling](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults), [Circuit Breaker](https://learn.microsoft.com/en-us/azure/architecture/patterns/circuit-breaker), [Idempotent Consumer](https://learn.microsoft.com/en-us/azure/architecture/patterns/idempotent-consumer), [Sequential Convoy](https://learn.microsoft.com/en-us/azure/architecture/patterns/sequential-convoy), [Choreography](https://learn.microsoft.com/en-us/azure/architecture/patterns/choreography)

## About the author

Wallace Espindola is a Solution Architect who works with Java, Spring Boot, cloud-native and distributed systems. Most of the failure modes in this article are reproduced as tests in his open-source examples repository.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
