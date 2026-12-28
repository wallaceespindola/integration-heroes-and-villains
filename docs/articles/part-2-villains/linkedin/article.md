---
author: Wallace Espindola
email: wallace.espindola@gmail.com
linkedin: https://www.linkedin.com/in/wallaceespindola/
github: https://github.com/wallaceespindola/
description: Ten design review questions, one per integration failure mode, with the fix to discuss when the answer is weak, from dual writes to distributed monoliths.
---

# Ten questions that expose a fragile integration design

![Abstract banner for an article on design review questions for integration failure modes](banner.png)

**TL;DR:** Integration designs usually get reviewed on the happy path. These ten questions, one per failure mode, move the review to what happens after a crash, a redelivery or a contract change, with the fix to discuss when the answer is weak.

An integration design usually reaches review as a diagram with boxes, arrows and a broker in the middle. Everybody can follow the arrows, so the discussion drifts to product choices and naming. Nobody asks what the system looks like if a process dies halfway along one of them.

I'd rather spend that hour on failure. Below are ten questions I'd bring, each aimed at one failure mode. I've given the failure modes villain names because "that's a Double Dealer" is quicker to say in a meeting than a paragraph on dual writes. Tests that reproduce most of them, in Java 25, are in the [integration-heroes-and-villains repository](https://github.com/wallaceespindola/integration-heroes-and-villains).

If you're here because something is already broken, start from the symptom instead:

![Triage diagram from symptom to villain to fix: double charges lead to the idempotent consumer, saved orders with nothing downstream to the outbox, revived cancelled orders to ordering by key, general slowness to timeouts and a breaker, and lockstep releases to new service boundaries](diagrams/symptom-triage.png)

## Where an event can get lost

**1. If the process dies right after the commit, who finds out?** This one exposes The Double Dealer (dual writes): the service writes to its database, then publishes to a broker, with no transaction around both. Here's the failure, trimmed from a test in the repo:

```java
database.inTransaction(connection -> {
    OrderService.insertOrder(connection, "order-1", AMOUNT);
    return null;
});
assertThrows(IllegalStateException.class, () -> brokenBroker.publish(Lab.message("m-1", "OrderPlaced", 1)));

assertEquals(1, Lab.count(database, "orders"));
assertEquals(0, delivered.size());
```

The order exists and the event doesn't. "We retry the publish" is the answer to worry about, since the retry dies with the process. The fix to discuss is a [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html), which stores the event in the same transaction as the order and lets a separate relay send it.

**2. Where does a message go when nobody can handle it?** The Message Devourer (message loss) lives in the gaps after publishing: an unknown type that hits a map lookup and vanishes, or a consumer that acknowledges before it finishes. Ask for the name of the [dead letter channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html), then for the person who looks at it. A dead-letter queue without an alert is a slower way to lose messages. The outbox won't help here, because it only protects the producer side.

## What the consumer assumes

**3. What happens if this message arrives twice?** The Duplicator (duplicate processing) needs only a consumer that crashes after charging and before acknowledging. The broker redelivers and the customer pays again. "Our broker doesn't do that" should start a longer conversation. I'd look for a message id that stays the same across redeliveries, and a record of processed ids saved in the same transaction as the effect. If the effect is a call to a card provider, ask about its idempotency key as well.

**4. What if "cancelled" arrives before "placed"?** The Sequence Breaker (out-of-order events) turns a cancelled order back into a paid one when the consumer applies whatever came last. Kafka keeps order within a partition and not across a topic, so the follow-up is which key the producer uses. The order id is usually the right one. A resequencer can also hold early messages, but one missing message then blocks everything behind it, so ask for the timeout.

**5. Can a field change its meaning without breaking the parser?** The Schema Shifter (breaking contract changes) is at its worst when nothing fails. In the repo's example, a new contract sends 4990 in cents, and code that still thinks in euros reads 4,990.00 where the customer spent 49.90. A schema registry can check structure. Meaning needs explicit field names such as `amountMinor`, versioned contracts and a contract test on the consumer side.

![Magnifying glass with a brass rim and red handle lying on a polished wooden table next to the base of a lamp](images/magnifying-glass.jpg)

*Photo by [Alexandr Popadin](https://unsplash.com/@irrabagon) on [Unsplash](https://unsplash.com/photos/d3KjJHhblTI)*

## What a slow dependency does to everyone else

**6. If this service takes 30 seconds to answer, what else stops?** The Cascade (cascading failure) spreads through callers that wait. Threads pile up on one slow dependency until pages that never needed it stop responding too. Ask for the timeout on every arrow, in numbers. If the reply is "the default", somebody should look up what the default is before the review ends. After that come the circuit breaker and a limit on how many threads one dependency may hold.

**7. How many times can one click reach the last service?** This is the question for Retry Storm (uncontrolled retries), and I like it because the answer is arithmetic. Three attempts in the client and three in the service behind it make nine calls. The repo has a test for exactly that: 100 requests become 900 calls to a service that is already failing.

[Microsoft's guidance on transient faults](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) advises against duplicated layers of retry code in most cases, and recommends jitter and a retry budget. I'd pick one layer to own the retries and write its name on the diagram. Then go back to question 3, because retrying an operation that isn't idempotent is still unsafe.

## What the arrows say about the boundaries

The last three are about structure, so a passing test suite says little about them. I'd expect them to be the most expensive to fix later.

**8. Which services do we change to add one more consumer?** If a loyalty service needs `OrderPlaced` and the order service has to be modified and redeployed for it, you've met Dr. Tight Coupling (tight coupling). Publishing events removes that dependency. The one on the event's schema stays, which is why question 5 comes up again for every new event.

**9. Can someone list every connection without opening the code?** The Spaghetti King (point-to-point integration) grows one reasonable connection at a time. Each link was a quick fix and none was a design decision. A broker and a router give the connections one visible place, provided the routing rules stay simple. Otherwise the tangle has only moved.

**10. When did we last release one of these services alone?** Lord Distributed Monolith (distributed monolith) is a set of services that have to be deployed together. Ask for the last solo release and check the shared database tables while you're there. More events won't repair boundaries drawn in the wrong place. Sometimes merging two services is the better design, and a review should be allowed to conclude that.

## How I'd run the review

I wouldn't read the ten questions aloud in order. I'd choose one business operation, such as placing an order, and follow it along the diagram:

1. Mark every point where a process could stop between two side effects, and ask questions 1 to 3 there.
2. Write the timeout and the number of attempts on each synchronous arrow, then multiply the attempts along the path.
3. For each event, write down its key, its version and who owns the contract.
4. Record every "we accept this risk" with a name next to it.

The fourth step matters to me as much as the fixes. "We may lose a page-view event" is a perfectly good decision when somebody made it on purpose.

## Where these questions stop helping

A design with ten good answers can still fail. The questions check the design and can't see the code, the configuration or what happens under real load. A breaker with the wrong threshold passes this review easily.

They can also push a team into building too much. For a small system with one database, most answers should be "it's a local transaction", and adding a broker to have something to say about question 3 would be a step backwards. And every fix brings its own follow-up: an outbox delivers at least once, so it creates the duplicates that the consumer then has to handle.

## Summary

The happy path rarely needs an hour of review. A crash after the commit, a second delivery, a slow dependency and a contract that changes meaning do. If you only have time for three, I'd take 1, 3 and 7: they're quick to ask, and the wrong answers cost money or take the system down. The first part of this series covers the other side, the ten patterns that answer these questions and what each one costs.

Which question would you add from your own design reviews? Let me know your thoughts in the comments.

---

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights? Check out my GitHub, LinkedIn, and Speaker Deck.

Happy coding!

Wallace Espindola, Solution Architect

- GitHub: <https://github.com/wallaceespindola/>
- LinkedIn: <https://www.linkedin.com/in/wallaceespindola/>
- Speaker Deck: <https://speakerdeck.com/wallacese>

**#softwarearchitecture #distributedsystems #microservices #systemdesign #java**
