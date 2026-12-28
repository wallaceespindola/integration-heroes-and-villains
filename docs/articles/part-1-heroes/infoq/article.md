<!--
Meta description: Ten integration patterns read against dated sources from 1987 to 2019, showing how reliability moved from the message channel into application code.
Tags: enterprise integration patterns, microservices, event-driven architecture, transactional outbox, saga, idempotency, circuit breaker
Exclusivity: do not publish this version elsewhere for 4 weeks after InfoQ publishes it.
-->

# From Message Routing to Reliability: Ten Integration Patterns Reconsidered

![Banner for an article on ten integration patterns](banner.jpg)

*By Wallace Espindola, Solution Architect · [wallace.espindola@gmail.com](mailto:wallace.espindola@gmail.com) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/) · [GitHub](https://github.com/wallaceespindola/)*

**TL;DR:** The integration patterns most teams discuss today are less about moving messages and more about surviving failure. The ideas are old. What changed is who implements them, and each pattern brings an obligation that belongs in the design.

## Key Takeaways

- Reliability was already present in the 2003 integration catalog and the 1987 saga paper, so the change since then is one of emphasis and ownership.
- Moving logic out of the middleware and into services also moved duplicate handling, compensation and failure isolation into application code, where each team has to implement and test them.
- Several patterns only work in combination: a saga step needs a safe way to publish, an outbox relay can publish twice, and its consumers therefore have to be idempotent.
- Design reviews become more useful when every proposed pattern is recorded with the obligation it creates, such as a retention period, a correlation ID or a watched dead-letter channel.
- A local transaction or a direct call remains the better design when one database can hold the operation or the caller needs the answer immediately.

## The catalog and the conversation have drifted apart

An architect who asks for "integration patterns" in a design review can receive two different lists. One is about messages: channels, routers, translators. The other is about failure: circuit breakers, sagas, outboxes, idempotent consumers. Both lists are used for the same systems, often in the same meeting, and they are rarely compared.

This article compares them. It takes ten patterns in common use, reads them against dated sources and asks which concerns moved, and to whom. Five of the ten come from the [Enterprise Integration Patterns catalog](https://www.enterpriseintegrationpatterns.com/patterns/messaging/toc.html) (EIP), although one of those is a reliability pattern. The other five come from architecture, microservices and resilience work.

The [companion repository](https://github.com/wallaceespindola/integration-heroes-and-villains) gives each pattern a comic-book name as a memory aid and implements most of them in small Java classes. Apart from one class name, the names appear only in the table below. A second article covers the failure modes these patterns are meant to stop.

| Pattern | Name in the repository | Origin | Main concern |
| --- | --- | --- | --- |
| Event-driven architecture | The Event Master | Architectural style | Moving information |
| Publish/subscribe | The Multiplier | EIP | Moving information |
| Message queue | The Messenger | EIP (Point-to-Point Channel) | Moving information |
| Content-based router | The Navigator | EIP | Moving information |
| Message translator | The Translator | EIP | Moving information |
| API gateway | The Gatekeeper | Microservices | Controlling entry |
| Idempotent consumer | The Deduplicator | EIP (Idempotent Receiver) | Surviving failure |
| Transactional outbox | The Outbox Warden | Data consistency | Surviving failure |
| Saga, orchestrated | The Orchestrator | Data consistency | Surviving failure |
| Circuit breaker | The Circuit Guardian | Resilience | Surviving failure |

The last column is this article's own classification. A queue also absorbs failures, for example, but it is usually introduced to move work from one side to the other.

## Reliability was in the sources from the start

A tidy history would say that routing came first and reliability came later. The sources do not support it.

In January 1987, Hector Garcia-Molina and Kenneth Salem published [Sagas](https://www.cs.princeton.edu/research/techreps/598) as a Princeton technical report. Their problem was long-lived transactions that hold database resources for a long time. They proposed splitting such a transaction into a sequence that can interleave with others, with compensating transactions to undo the partial effects when the sequence cannot finish. The paper predates microservices by decades and starts from a database problem.

Gregor Hohpe and Bobby Woolf's [Enterprise Integration Patterns](https://martinfowler.com/books/eip.html) followed in 2003. Its catalog groups patterns by their place in a messaging system: channels, message construction, routing, transformation, endpoints and system management. Failure is there too. Guaranteed Delivery asks what happens when the messaging system itself fails. The [Dead Letter Channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html) covers messages that cannot or should not be delivered. The [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) starts from a plain warning: "Even when a sender application only sends a message once, the receiver application may receive the message more than once."

So the 2003 catalog already told architects to expect duplicates. The organizing idea was still the path of a message, and the reader was assumed to have a messaging system in the middle.

![Six dated sources in three groups: sagas in 1987 and Enterprise Integration Patterns in 2003, circuit breaker and microservices in March 2014, and event-driven meanings in 2017 followed by the outbox with change data capture in 2019](diagrams/routing-to-reliability.jpg)

*Figure 1: The dated sources used in this article. Teal marks sources mainly about surviving failure, indigo marks sources mainly about moving information. Arrows show publication order only.*

## In 2014 the logic moved to the endpoints

Two texts published in the same month show the turn.

On 6 March 2014, Martin Fowler described the [circuit breaker](https://martinfowler.com/bliki/CircuitBreaker.html), crediting Michael Nygard's book *Release It* with popularizing it. A protected call is wrapped in an object that monitors for failures. Once failures reach a threshold, further calls return an error without reaching the dependency. There is no message or channel in this pattern. It lives in the caller.

Between 10 and 25 March 2014, James Lewis and Martin Fowler published [Microservices](https://martinfowler.com/articles/microservices.html) in installments. One section is titled "Smart endpoints and dumb pipes" and contrasts the style with products that put "significant smarts into the communication mechanism itself," with the enterprise service bus as its example. Another section, on designing for failure, warns that "any service call could fail due to unavailability of the supplier." On data, the article says these architectures avoid distributed transactions and accept that consistency "may only be eventual consistency and problems are dealt with by compensating operations."

Taken together, those positions reassign work. If the pipe is simple, something else must detect duplicates, translate formats and decide what to do after a partial failure. If distributed transactions are avoided, something else must undo a half-finished operation. That something is application code, owned by a service team. This is my reading of the consequence; the article itself argues for the style on wider grounds.

The API gateway fits the same move. The [pattern description on microservices.io](https://microservices.io/patterns/apigateway.html) calls it "the single entry point for all clients," and lists the insulation of clients from how the application is partitioned as a benefit. It deals with the outside edge of a system whose inside has been split. (Azure's catalog also has a pattern called [Gatekeeper](https://learn.microsoft.com/en-us/azure/architecture/patterns/), which is about validating and sanitizing requests on a dedicated host. It is a different pattern from the one in the table above.)

![Aerial view of a highway interchange with curved ramps crossing over several parallel roads](images/highway-interchange.jpg)

*Photo by [Haim Charbit](https://unsplash.com/@haim_charbit18) on [Unsplash](https://unsplash.com/photos/sTfJ10a5-CM)*

## Events made the gap between state and message visible

By February 2017 the word "event" was carrying several meanings. Fowler's article [What do you mean by "Event-Driven"?](https://martinfowler.com/articles/201701-event-driven.html) separated four: event notification, event-carried state transfer, event sourcing and CQRS (Command Query Responsibility Segregation). It credits event notification with a low level of coupling. It also describes the price: a flow that runs across several notifications is not "explicit in any program text," so it may only become visible by monitoring a live system.

The second problem is smaller and easier to miss. A service that changes its own data and then announces the change performs two writes, to two systems. In February 2019, Gunnar Morling's [article on the Debezium blog](https://debezium.io/blog/2019/02/19/reliable-microservices-data-exchange-with-the-outbox-pattern/) described the case for a database and Apache Kafka, which cannot share one transaction. Either write can succeed alone. The answer is an outbox table: the event is stored in the same local transaction as the business data, and change data capture reads it from the database's transaction log and publishes it.

The same article gives the consumer a duty. Events can arrive more than once after a failure, so each carries a unique identifier that the consumer checks. That is the Idempotent Receiver of 2003, now required by a producer-side pattern. The current [transactional outbox description](https://microservices.io/patterns/data/transactional-outbox.html) says it directly: "The Message relay might publish a message more than once."

## What each pattern commits a team to

Reading the ten patterns this way changes the design question. "Which pattern solves this?" is only half of it. The other half is what the team has to build or operate once the pattern is in place.

![Map of ten integration patterns and what each one requires: the saga leads to the outbox, the outbox, queue and publish/subscribe lead to the idempotent consumer, and others lead to correlation IDs, dead-letter channels, versioned contracts, timeouts and spare capacity](diagrams/pattern-obligations.jpg)

*Figure 2: An arrow means "commits you to." Indigo: patterns that move information. Teal: patterns that control entry or handle failure. Amber: obligations that are not patterns in this set of ten. The saga arrow shows the outbox route; event sourcing is the alternative.*

The longest chain starts at the saga. The [saga description on microservices.io](https://microservices.io/patterns/data/saga.html) notes that a service "must atomically update its database *and* publish a message/event" for the saga to be reliable. The page lists two ways to do that, event sourcing and the transactional outbox. With the outbox, the relay can send twice, so participants need idempotent handling. Idempotent handling needs a stable key and a record of processed messages. A team that approves "a saga" on this route has approved all four, whether or not the document says so.

The chain also has a gap that no arrow closes. Sagas lack isolation, so concurrent sagas can see each other's intermediate state. The same page says developers have to design countermeasures for that, along with the compensating transactions themselves. Compensation is a business decision: refunding a payment and cancelling a hotel room are not database rollbacks.

The other obligations are shorter and just as easy to leave out:

- Publish/subscribe and event-driven designs need a correlation ID. Azure's [publisher-subscriber guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/publisher-subscriber) says decoupling makes the end-to-end flow harder to trace and recommends one in every message.
- Event-driven designs and translators need contract versioning. A translator can absorb a changed format. It cannot detect that a field kept its name and changed its meaning.
- Routers need a destination for the unknown. The [Content-Based Router](https://www.enterpriseintegrationpatterns.com/patterns/messaging/ContentBasedRouter.html) page also cautions that the router "can become a point of frequent maintenance."
- Queues need backlog monitoring. Azure's [load-leveling guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/queue-based-load-leveling) points out that the queue keeps growing, and latency with it, when producers are on average faster than consumers.
- Gateways need capacity and redundancy, because they [can introduce a bottleneck or a single point of failure](https://learn.microsoft.com/en-us/azure/architecture/patterns/gateway-routing).
- Circuit breakers need timeouts, a threshold and a defined response for the open state. Azure's [circuit breaker guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/circuit-breaker) warns that a long timeout can block threads before the breaker reacts at all.

## Inside the most requested reliability pattern

The idempotent consumer is where most of these arrows end, so it is worth seeing how small it is. This is the central method from the repository's `Deduplicator` class:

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

`firstTime` inserts the consumer name and message id into a table with a primary key on both, and returns false when the row already exists. The important property is the transaction boundary. The id and the business effect commit together, so a failed effect leaves no record behind and the message can be retried. The repository's tests check both cases: a redelivered payment is charged once, and a failed charge can be processed again.

The boundary is also the limit. The guarantee covers effects in the same database. A call to an external card provider sits outside the transaction, and there the provider's own idempotency key has to do the work. Azure's [idempotent consumer guidance](https://learn.microsoft.com/en-us/azure/architecture/patterns/idempotent-consumer) describes the same split, and adds that deduplication records should outlive the period in which the broker can still redeliver, including messages that operators resubmit from a dead-letter queue.

That guidance also states why the pattern has not been replaced by better brokers. A broker with exactly-once semantics can guarantee only the operations it controls, and the side effects of a consumer in other systems are not among them. A more accurate promise for a design document is at-least-once delivery with idempotent processing, with its scope written down.

## Where the patterns do not pay off

None of the ten is a default.

When one database can hold the whole operation, a local transaction is simpler than a saga and gives isolation as well. When losing an occasional event is acceptable, an outbox adds a table, a relay and publication delay for little return. When an operation is naturally idempotent, such as setting a status to a fixed value, a store of processed ids is unnecessary.

Messaging itself has a boundary. A caller that needs an answer now is better served by a direct call. Asynchronous messaging removes the need for both sides to be up at once, and leaves the coupling to schema and meaning in place. For a small system with one team, that trade can be a net loss.

Circuit breakers have a less familiar exception. Azure's guidance lists message-driven and event-driven architectures among the cases where the pattern might not be suitable, because failed messages are often routed to a dead-letter queue and the built-in isolation and retry are often sufficient. A breaker around a consumer's outbound HTTP call can still make sense. Adding one to every consumer by policy is harder to justify.

There is a limit to this analysis as well. Figure 1 rests on six sources chosen because they are dated and readable today. They show when an idea was written down in a well-known place. They do not show when the industry adopted it, and I have no adoption data to offer.

## Using this in a design review

The practical consequence fits in a design template. For each pattern in the proposal, record three things: the failure it addresses, the obligation it creates, and the owner of that obligation. "Transactional outbox" then becomes "prevents an order without an event; may publish twice; billing and warehouse teams deduplicate by message id and keep ids longer than the replay window."

Two checks follow. If an obligation has no owner, the pattern is not finished. If nobody can name the failure, the pattern is probably not needed yet.

Order matters too. Because so many patterns lead to the idempotent consumer, it is a sensible one to put in place before the outbox, the saga or any automated replay. The reverse order works until the first redelivery.

## Conclusion

The core set of integration patterns did not swap routing for reliability. Channels, routers and translators are still doing their original jobs, and compensation and duplicate handling were in print by 1987 and 2003. What moved is the responsibility. As the middle of the system became simpler, services took over duplicate detection, compensation, atomic publication and failure isolation.

That makes the obligations part of the architecture. A design document that names its patterns should also say what each one requires and which team provides it.

## References

- Hector Garcia-Molina and Kenneth Salem, [Sagas](https://www.cs.princeton.edu/research/techreps/598), Princeton University technical report TR-070-87, January 1987
- Gregor Hohpe and Bobby Woolf, [Enterprise Integration Patterns](https://martinfowler.com/books/eip.html), 2003, and the online [pattern catalog](https://www.enterpriseintegrationpatterns.com/patterns/messaging/toc.html)
- Martin Fowler, [CircuitBreaker](https://martinfowler.com/bliki/CircuitBreaker.html), 6 March 2014
- James Lewis and Martin Fowler, [Microservices](https://martinfowler.com/articles/microservices.html), March 2014 (last installment 25 March)
- Martin Fowler, [What do you mean by "Event-Driven"?](https://martinfowler.com/articles/201701-event-driven.html), 7 February 2017
- Gunnar Morling, [Reliable Microservices Data Exchange With the Outbox Pattern](https://debezium.io/blog/2019/02/19/reliable-microservices-data-exchange-with-the-outbox-pattern/), Debezium blog, 19 February 2019
- Chris Richardson, microservices.io: [Transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html), [Saga](https://microservices.io/patterns/data/saga.html), [API gateway](https://microservices.io/patterns/apigateway.html)
- Microsoft, Azure Architecture Center: [Cloud design patterns](https://learn.microsoft.com/en-us/azure/architecture/patterns/), [Circuit Breaker](https://learn.microsoft.com/en-us/azure/architecture/patterns/circuit-breaker), [Idempotent Consumer](https://learn.microsoft.com/en-us/azure/architecture/patterns/idempotent-consumer), [Publisher-Subscriber](https://learn.microsoft.com/en-us/azure/architecture/patterns/publisher-subscriber), [Queue-Based Load Leveling](https://learn.microsoft.com/en-us/azure/architecture/patterns/queue-based-load-leveling), [Gateway Routing](https://learn.microsoft.com/en-us/azure/architecture/patterns/gateway-routing)

## About the author

Wallace Espindola is a Solution Architect focused on Java, Spring Boot, cloud-native and distributed systems. He maintains the open-source repository behind this article, which implements the patterns as small Java classes with tests.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
