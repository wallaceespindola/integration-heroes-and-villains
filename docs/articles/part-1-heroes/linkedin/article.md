---
author: Wallace Espindola
email: wallace.espindola@gmail.com
linkedin: https://www.linkedin.com/in/wallaceespindola/
github: https://github.com/wallaceespindola/
description: A solution architect's order for adopting ten integration patterns, from circuit breaker to API gateway, with what each choice commits you to operate and maintain.
---

# Ten integration patterns, and the order I'd adopt them in

![Abstract banner for an article on the order of adopting ten integration patterns](banner.png)

**TL;DR:** Protect the remote calls you already make, then add a queue together with an idempotent consumer, then the outbox. Events, translation, routing, sagas and a gateway come later, each when a specific problem asks for it.

Picture an order service that calls billing, stock and email over HTTP. It works until billing slows down and checkout slows down with it. Someone draws a new version on the whiteboard, and by the end of the meeting it has a broker, a saga engine and an API gateway.

Each box on that drawing solves something, and each one also has to be operated, monitored and explained to the next person who joins. So I look at two things before adding one: which failure it removes, and what it commits us to afterwards.

This article is my order of adoption for ten patterns, based on how they depend on each other. It's an opinion, and I have no adoption data behind it. To make the patterns easier to remember I gave each one a superhero name, and the code for most of them is in [integration-heroes-and-villains on GitHub](https://github.com/wallaceespindola/integration-heroes-and-villains), in plain Java 25 with tests that need no broker.

![Map of the ten patterns by position: the API gateway at the edge, the outbox and saga inside the producer, events, publish/subscribe, router and queue in transit, and the translator, idempotent consumer and circuit breaker inside the consumer](diagrams/hero-map.png)

## First, protect the calls you already make

The Circuit Guardian (circuit breaker) comes first because it needs no new infrastructure. If one service calls another over the network, you can use it this week. It stops calling a dependency that keeps failing and returns a fallback, so the caller doesn't go down too.

In the repo, a test sends 100 requests to a service that always fails. With a window of 10 calls and a 50% failure threshold, the service receives 10 calls before the breaker opens. Every request gets the fallback, and once the breaker is open they no longer touch the failing service.

You're now committed to a threshold and a fallback, and both need an owner. A threshold set too low cuts off a healthy service, and one set too high never opens. The fallback is a product decision: a list of bestsellers can replace recommendations, but I can't think of a decent fallback for "was the card charged?" You also need timeouts next to the breaker, because a call that hangs hasn't failed yet.

## Then a queue, with deduplication from day one

The Messenger (message queue) is next, for work the user doesn't have to wait for. Checkout stops depending on the invoice service being up at that moment. In exchange you get backlogs: somebody has to watch queue depth and message age, and decide what happens when the consumer can't keep up.

I'd never ship that queue without The Deduplicator (idempotent consumer). The [Idempotent Receiver page](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html) of Enterprise Integration Patterns says it plainly: even when the sender sends a message once, the receiver may get it more than once. In the repo's version, the message id and the business effect commit in one database transaction, so a repeated message is skipped and a failed one can be retried.

The commitment here is a stable message id, set by the producer and kept across redeliveries, plus a table of processed ids that grows until you expire it. There's a scope limit as well. The transaction covers effects in your own database. If the consumer calls an external card provider, you need that provider's idempotency key.

## The outbox, once an event matters

Now the order service saves an order and publishes an event, and those are two separate operations. A crash between them leaves an order nobody downstream hears about. The Outbox Warden (transactional outbox) writes the event to a table in the same transaction as the order:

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

`OrderService` never talks to the broker. A separate relay reads the table and publishes, so if the broker is down the event waits.

This is why deduplication comes earlier in my order. The relay can crash after publishing and before marking the row, and then it publishes again. [The pattern's own description](https://microservices.io/patterns/data/transactional-outbox.html) lists this and concludes that the consumer must be idempotent. If you add the outbox first, you've swapped lost events for duplicated ones.

You also take on a relay to run and some publication latency. If losing an occasional event is acceptable (a page-view counter, say), skip it.

![Pink, yellow and red sticky notes pinned to a grey-blue board, with the ones in the background out of focus](images/sticky-notes.jpg)

*Photo by [Patrick Perkins](https://unsplash.com/@patrickperkins) on [Unsplash](https://unsplash.com/photos/ETRPjvb0KM0)*

## Events, when a second consumer shows up

With reliable publishing in place, The Multiplier (publish/subscribe) is a small step. Billing already consumes `OrderPlaced`, now loyalty wants it too, and the producer doesn't change.

The Event Master (event-driven architecture) is a bigger decision, because it applies that idea to the whole system: services announce facts and don't know who reacts. I'd let it grow out of a few useful events before declaring it the architecture.

The bill for both arrives when somebody asks what happened to order 1234. The answer is spread over several consumers, so correlation ids and tracing should be there before the third subscriber. Users will also see data that is correct but late, and the screens have to account for that. And your event schema is now a public contract, which leads to the next two.

## Translation and routing, when contracts multiply

The Translator (message translator) earns its place when a second version of a message appears, or when another system's model starts leaking into yours. It turns every known format into one internal model, and only that class knows the old shapes. You commit to maintaining it, and to checking meaning as well as structure. An amount that changes from euros to cents still parses fine.

The Navigator (content-based router) sends each message to a destination based on its content. I'd wait until there are several message types with different handlers. From the first day it needs somewhere to put messages it doesn't recognize. In the repo, an unknown type goes to a dead-letter channel. Keep the rules boring, on message type if possible. Once business conditions move into the router, every team needs a change there.

## Sagas and the gateway, last on my list

The Orchestrator (saga) coordinates local transactions across services and runs compensations when a step fails. It's the pattern I'd postpone the longest, because it leans on earlier ones: [the saga description](https://microservices.io/patterns/data/saga.html) says each service must atomically update its database and publish a message, and names the outbox as one way to do it.

It also costs the most design time. Every step needs an undo that makes sense to the business, and concurrent sagas can see each other's unfinished work. Before accepting that, check whether the steps could live in one service with one database. A local transaction is much cheaper.

The Gatekeeper (API gateway) is last only because it's independent of the others. If you have several external clients calling several services today, move it to the front. With one web application and two services, I'd leave it out. It gives you a single place for access control and routing, and it can become a bottleneck that every request and every team goes through.

## Where this order doesn't fit

The sequence assumes you start from services that call each other over HTTP. Some situations change it:

- **You already run a broker.** Start with the idempotent consumer, then check how events get published.
- **You have one team and one database.** You probably need none of the messaging patterns yet.
- **The caller needs the answer now.** Reads and checks the user is waiting for don't belong on a queue.
- **The same incident keeps coming back.** Repeated double charges or missing events set your priority better than any list.

The repo has limits too. Its tests use an in-memory database and a stand-in for the broker, so they show the logic of each pattern and say nothing about throughput. The gateway, the queue and event-driven architecture as a whole aren't covered by code.

## Summary

My order is breaker, queue with deduplication, outbox, publish/subscribe and events, translator, router, saga, with the gateway whenever the edge needs it. The one part I'd defend in any design review is the dependency: consumers that tolerate duplicates come before anything that can produce them. The rest should follow the failures you have. The second part of this series looks at those failures, ten villains with the same treatment.

Which of these did you adopt first, and would you pick the same one again? Let me know your thoughts in the comments.

---

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights? Check out my GitHub, LinkedIn, and Speaker Deck.

Happy coding!

Wallace Espindola, Solution Architect

- GitHub: <https://github.com/wallaceespindola/>
- LinkedIn: <https://www.linkedin.com/in/wallaceespindola/>
- Speaker Deck: <https://speakerdeck.com/wallacese>

**#softwarearchitecture #microservices #integrationpatterns #eventdriven #java**
