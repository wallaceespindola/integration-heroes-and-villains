<!--
Medium metadata
Tags: Software Architecture, Microservices, Distributed Systems, Design Patterns, Software Engineering
Meta description: Ten integration patterns as characters, each with a declared weakness. An essay on why design discussions improve when the cost of a pattern travels with its name.
-->

# What if every integration pattern had a weakness we said out loud?

*A pattern's name travels through a project easily. Its cost usually stays behind in a book.*

![Banner with the words Say the weakness over green and blue light waves crossing at a bright point](banner.png)

*By [Wallace Espindola](https://www.linkedin.com/in/wallaceespindola/), Solution Architect*

**TL;DR:** Pattern names carry the benefit and drop the cost. I turned ten integration patterns into characters, each with one declared weakness, because a character with a flaw makes the trade-off easier to raise in a design discussion.

Picture a design review for an order platform. Someone draws a box between the order service and the broker, writes "outbox" on it, and the room nods. Everybody knows the pattern, or knows the name well enough to nod. The meeting moves on to the next box.

The nod covers a lot of ground. It accepts that events will reach consumers a little later than the order was saved. It also accepts that some events will arrive twice, so every consumer, including the ones owned by teams who aren't in the room, has to cope with repeats. Those consequences are well documented. They just weren't mentioned, because the word on the box doesn't mention them.

I think this happens because of how pattern names work. A name is a compression of a problem, a solution and a set of consequences, and in conversation the consequences are the part that gets lost. So I tried an experiment: ten integration patterns cast as comic book heroes, each one with a power and a weakness. The cast, the trade-offs and small runnable Java examples are in [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains). This essay is about the weakness half of that sheet, and why I'd like it to be as well known as the power half.

## The name keeps the promise and loses the price

Pattern catalogs do state the price. The [Azure cloud design patterns catalog](https://learn.microsoft.com/en-us/azure/architecture/patterns/) says it in one plain sentence: "Each cloud design pattern has trade-offs." It goes further and says a pattern is a good fit when its problem matches yours and when its trade-offs are ones you can accept.

That second condition is the one I find hard to apply in a meeting. To accept a trade-off you have to know it, and to know it somebody has to say it. Yet a sentence like "the outbox means duplicates" can sound like an objection. The person saying it looks as if they're against the design, when they may only be reading the other half of the page.

A weakness that belongs to a character sounds different. If the hero on the whiteboard is known to have a flaw, asking about the flaw is an ordinary question about the character. Nobody has to defend a proposal to answer it. I can't prove this works, and I have no study to point to. It's an opinion about how people talk, and it's cheap to test in your next review.

Here is the full cast, placed where each one lives in a typical message flow:

![Map of the ten heroes by position in a message flow: The Gatekeeper at the edge, The Outbox Warden and The Orchestrator inside the producer, The Event Master, The Multiplier, The Navigator and The Messenger in transit, and The Translator, The Deduplicator and The Circuit Guardian inside the consumer](diagrams/hero-map.png)

I grouped the weaknesses below by the kind of cost they carry, which cuts across that map. Some costs show up in operations, some in the business rules, and some in work handed to another team.

## Weaknesses that arrive with success

A few of these patterns become harder to live with exactly when they're doing well.

The Gatekeeper is the API (Application Programming Interface) gateway: one entrance to many services, with access control and routing in one place. Its weakness is becoming a bottleneck. That covers traffic, and I'd extend it to people. When every team needs a change in the same gateway to ship its own feature, the queue of change requests can hurt more than the extra network hop.

The Navigator, a content-based router, has a similar flaw. It looks at a message and picks the destination, which removes a pile of direct connections between systems. Then the routing rules grow, because each new exception is one more small rule, and the router ends up knowing a bit of everybody's business. The tangle you removed from the network can grow back inside one component.

The Multiplier is publish/subscribe. One message goes to every subscriber, and a new subscriber needs no change in the producer. The price is traceability from end to end. When a customer asks why they never received an email, "the event was published" answers very little, and you need correlation across all the subscribers to say more.

The Event Master, which is event-driven architecture as a whole, pays that price at a larger scale. Systems stop knowing about each other, and in exchange you get operational complexity and eventual consistency. Somebody will open a screen and see data that isn't up to date yet. Whether that's fine is a product decision, and it deserves to be made by someone who knows it's being made.

The Messenger, a plain message queue, hides its weakness best. A queue lets the producer carry on while the consumer is slow or down, so the producer looks healthy during the whole problem. The backlog grows on the other side. If nobody watches the age of the oldest message, the first alert may well be a customer.

None of these flaws rules the pattern out, and each one tells you what to watch before the first incident. A bottleneck suggests an owner and a capacity plan. A backlog suggests an alert.

## The outbox pays with somebody else's work

The most interesting weaknesses, to me, are the ones that land on another team.

The Outbox Warden stands for the transactional outbox. The service writes the order and the event in the same database transaction, and a separate relay publishes the event later. An order can't exist without its event, or the other way round. It's a good trade, and I'd make it for any event the business can't afford to lose.

The relay can crash after publishing and before recording that it published. When it comes back, it publishes again. The [transactional outbox page on microservices.io](https://microservices.io/patterns/data/transactional-outbox.html) lists this as an issue of the pattern and draws the conclusion directly: the consumer must be idempotent.

Read that as a sentence about organization. The producer team adopts the outbox, and the consequence is a requirement on every consumer team. If the design document says only "we use an outbox", the requirement exists and nobody has received it.

The character who handles it is The Deduplicator, an idempotent consumer. Gregor Hohpe and Bobby Woolf's catalog calls it the [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html), a receiver "that can safely receive the same message multiple times". The core of the version in the repo is short. This is the `handle` method, from `Deduplicator.java`:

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

The message id and the business effect commit together. If the effect fails, the id rolls back too, and the message can be tried again. In the repo's tests, a redelivered payment message charges twice without this class and once with it.

I like this code, and I can still list what it doesn't do. It needs a stable message id, so a producer that generates a new id on every retry defeats it completely. It writes a row per message, and nothing in the class ever deletes one, so in production somebody has to decide how long to remember. And the guarantee covers effects in the same database only. If `effect` calls an external card provider, the rollback can't take that call back, and you need the provider's own idempotency key.

Three limits for about ten lines of code. All of them are questions I'd want answered before the first deployment, and the word "deduplication" on a diagram raises none of them.

## Undo is a promise from the business

The Orchestrator is a saga with a central coordinator. It runs a sequence of local transactions, and when one fails it runs compensating actions for the ones that already finished. The repo's example is a trip: the flight is booked, the hotel is booked, the payment is declined, so the hotel is undone and then the flight.

In a test that's two lines in a log. In a company, each "undo" is a policy. Can we cancel the hotel for free? What do we do when the cancellation itself fails? What does the customer see during the minutes when they have a flight and no payment? An architect can draw the compensation arrow, and only the business can say what it means.

There's a second weakness, and it's the one I'd put on the character sheet in larger letters: no isolation. Other processes can see the intermediate state while the saga is still running. The [saga pattern page on microservices.io](https://microservices.io/patterns/data/saga.html) lists the lack of isolation next to the lack of automatic rollback, and notes that developers need countermeasures against data anomalies. If you're used to database transactions, isolation is easy to assume without noticing, so it helps when the pattern says out loud that it has none.

If one database can hold the whole operation, a local transaction gives you all of this for free. I'd ask that question first, before anyone draws a coordinator.

![Very dark black and white photo of a conductor seen from behind, almost a silhouette, with a raised baton catching the light and the musicians barely visible in the shadows](images/conductor.jpg)

*Photo by [DM David](https://unsplash.com/@dm_david) on [Unsplash](https://unsplash.com/photos/xg-d53cAjk4)*

## Correct code, wrong meaning

Two of the heroes can run without errors and still be wrong, which makes their weaknesses the hardest to spot in a code review.

The Translator is the message translator. It converts one system's format into another's, and its flaw is semantic mismatch. In the repo, the first version of an order event carries a decimal amount, and the second carries minor units plus a currency. The number 4990 in the second version means 49.90 euros. Read it with the old contract's assumptions and it's an order of 4,990.00. Every type checks. The field even has a sensible value, only a hundred times too large.

A translator moves structure easily. Meaning has to be agreed between people, then written down, then tested with real examples from both sides. That maintenance never really ends, because both systems keep changing.

The Circuit Guardian, a circuit breaker, stops calling a service that keeps failing, which protects the caller and gives the failing service room to recover. Its weakness is the threshold. Set it too sensitive and it cuts off a dependency that had a brief hiccup. Set it too tolerant and it opens after the damage is done. The breaker in the repo opens at a 50% failure rate over a window of 10 calls, and those values suit a small, deterministic test. I wouldn't copy them into a production service, and I'd be a bit suspicious of any breaker whose numbers nobody can explain.

Both cases have the same consequence for a design document. "We use a circuit breaker" is incomplete until it says which numbers, and who revisits them.

## Why a character helps

You could do all this with a table. Pattern in one column, weakness in the other, done. I have nothing against the table, and the repo has several.

My reason for the characters is memory. A table row is read once. A guard who protects a vault of messages and sometimes delivers the same one twice is easier to recall three weeks later, when someone proposes an outbox and the table is in a wiki nobody has opened since. Comic book readers also expect the flaw. A hero without a weakness is a boring hero, and we'd do well to be equally bored by a pattern presented without one.

I value a second effect more than the memory aid. When every pattern has a weakness, choosing a pattern becomes choosing which problem you'd rather have. Late events or lost events. A saga to maintain or a larger database transaction. A gateway to look after or access rules repeated in each service. That's a more adult conversation than looking for the best practice, and it leaves room for the answer "neither, we don't have this problem yet".

It also makes combinations easier to justify. The Outbox Warden's flaw is duplicates, and The Deduplicator's power is handling duplicates, so the two belong together. The pairing follows from the weakness. If you only know the powers, the second pattern looks like extra work that someone added for elegance.

## Where the idea doesn't pay off

The characters have weaknesses of their own, and it would be odd to skip them here.

They get in the way in formal documents. An architecture decision record should say "transactional outbox", with the consequence written underneath, and leave The Outbox Warden out of it. The names are for explaining and remembering. Used in a production incident channel, they'd be tiring by the second message.

One weakness per hero is also a simplification. A real queue has more ways to disappoint you than backlogs and delays, and a real saga has more than two. The single flaw on the sheet is the first question to ask, and stopping there would give you false comfort. I'd rather have one flaw everybody remembers than nine that nobody reads, but I know what that choice leaves out.

Some teams don't need any of this. If two or three people own one application and one database, most of these patterns are solutions to problems they've avoided by staying small. My advice there is to keep the local transaction and come back later.

And the examples have limits. The repo's 20 tests run on an H2 database with no real broker, so they show the logic of a pattern and its flaw. They say nothing about throughput or about how a specific product behaves under load. The Gatekeeper, The Messenger and a full version of The Event Master aren't covered by code at all.

## Say the second sentence

What I'd change in practice is small. When a pattern is proposed, the person proposing it says two sentences: what it gives us, and what it costs us. "We'll use an outbox, so we don't lose order events. Consumers will see duplicates, so billing and loyalty both need to handle repeated ids."

The second sentence does two useful things. It turns a hidden assumption into a task with an owner, and it lets a colleague say "we can't accept that" while the design is still a drawing. If the proposer can't produce the sentence, that's worth knowing too, and it's no shame. It means the team needs another half hour with the documentation before the box goes on the diagram.

The characters are there to be remembered, and I care more about the habit behind them. Patterns are good tools with known costs, and the people who described the patterns already wrote many of those costs down. We can stop leaving them in the book. A companion essay looks at the other side of the universe, the ten failure modes these heroes were drawn to fight.

Which pattern in your current system has a weakness that everybody knows and nobody has written down? I'd like to read about it in the comments.

---

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
