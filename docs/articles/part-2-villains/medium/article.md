<!--
Medium metadata
Tags: Distributed Systems, Software Architecture, Microservices, Reliability, Software Engineering
Meta description: Lost events, double charges and retry storms usually start as sensible design decisions. An essay on ten failure modes and the assumptions behind them.
-->

# Why do distributed systems fail in the same ten ways?

*Most of these failures begin as a decision that looked fine in review, and was fine, until one bad day.*

![Banner with the words Same ten ways over purple and orange light waves crossing at a bright point](banner.png)

*By [Wallace Espindola](https://www.linkedin.com/in/wallaceespindola/), Solution Architect*

**TL;DR:** Distributed systems tend to fail in ten familiar ways, and most start as reasonable decisions that assumed a good day. I suggest writing that assumption down during design, while changing the answer is still cheap.

An order service saves the order, then publishes an event. Its HTTP client makes up to three attempts, because networks drop packets. The billing consumer acknowledges a message only after the work is done, so nothing gets lost if it crashes. A field in the order event is changed to minor units, because decimals in money are a known source of trouble.

I would approve every one of those in a code review. I suspect most people would. Now give that system one bad afternoon: the broker is unreachable for a minute, a downstream service slows down, a consumer restarts at the wrong moment, and one consumer is still on the old contract. The first decision loses an event. The second multiplies the load on a service that's already struggling. The third charges a customer twice, and the fourth reads 49.90 as 4,990.00.

That system is an invented example built from real mechanisms. I collected ten of them as comic book villains, with a runnable Java example for most, in [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains). The costumes are a memory aid. What interests me here is the question in the title: these failures are documented, named and well understood, so why do we keep building them?

## These rarely look like mistakes in review

My answer is that we look for mistakes, and these mostly aren't mistakes at the time we make them.

The Azure Architecture Center has a line about this in its [catalog of cloud design patterns](https://learn.microsoft.com/en-us/azure/architecture/patterns/): "Antipatterns often start as reasonable designs that work in testing or at low scale, but they degrade reliability or performance as load increases." The words "reasonable designs" matter to me there. They explain why code review doesn't catch these problems. The reviewer sees a reasonable design, because it is one.

What's missing from the diff is the condition the design depends on. "Save, then publish" depends on the process surviving between the two lines. "Try three times" depends on the failure being brief. None of that is visible in the code, and nobody writes it in the pull request, since it feels too obvious to say.

Here are the ten, placed where they enter:

![Map of ten failure modes by location: dual writes and direct dependencies inside the producer, message loss, out-of-order events, point-to-point links and breaking contracts in transit, duplicate processing, uncontrolled retries and cascading failure inside the consumer, and the distributed monolith across the whole system](diagrams/villain-map.png)

## Two lines with a gap between them

Start with the smallest one. The Double Dealer is the dual write: one operation goes to the database, a second goes to the broker, and nothing ties them together. This is the attack from `DoubleDealerTest`, trimmed to the part that matters:

```java
database.inTransaction(connection -> {
    OrderService.insertOrder(connection, "order-1", AMOUNT);
    return null;
});
assertThrows(IllegalStateException.class, () -> brokenBroker.publish(Lab.message("m-1", "OrderPlaced", 1)));

assertEquals(1, Lab.count(database, "orders"));
assertEquals(0, delivered.size());
```

The order is saved and nobody downstream will ever hear about it. In a test, the broken broker is right there in the variable name. In a service it's an ordinary publish call after an ordinary commit, and it will pass every environment where the broker is up.

The common defense is a [transactional outbox](https://microservices.io/patterns/data/transactional-outbox.html), where the event goes into a table as part of the order's own commit and a relay publishes it later. It moves the gap somewhere safer, where a crash produces a repeat instead of a loss. That repeat has to be handled by someone, which I'll come back to.

The Message Devourer is a relative of the dual write: message loss in general. The outbox protects the producer's side only. A message can still vanish in a broker without durable storage, or in a consumer that receives a type it doesn't know and does nothing. That last case is a plain map lookup with a null check, and it looks like defensive programming. In the repo it swallows a refund request without a log line. A [dead letter channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html) gives such messages a place to go, provided a person looks at it from time to time.

Both can fail silently. If the process dies between the commit and the publish, or the consumer ignores the message, nobody gets an exception. The order exists, the dashboard is green, and the first sign of trouble is a warehouse that never shipped.

## Safety measures that multiply

The next group consists of protections. We add them to make the system more reliable, and under stress they make it worse.

The Duplicator is duplicate message processing. At-least-once delivery is a sensible promise: the broker would rather send a message again than lose it. So a consumer that does its work and dies before acknowledging will get the same message again. If the work was a charge, the customer pays twice. Nothing malfunctioned. The broker kept its promise and the consumer had assumed a different one.

Retry Storm, uncontrolled retries, comes from the same good intentions. One team adds three attempts in the HTTP client. Another team, one layer up, adds three attempts around the whole call. Each is modest. In the repo's test, 100 requests through those two layers reach the failing service 900 times. That's a count from a deterministic test, so read it as arithmetic and not as a benchmark. Microsoft's guidance on [transient faults](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) describes the same case, a count of three on two calls adding up to nine attempts, and recommends avoiding duplicated layers of retry code.

Neither team did anything wrong inside its own repository. The multiplication appears only when the two layers are combined, and no single pull request shows that.

The Cascade, cascading failure, is where this leads. A slow dependency holds the caller's threads, the caller becomes slow, and its own callers start to wait. A recommendation box nobody would miss can take down a product page. Timeouts, bulkheads and a circuit breaker contain it. With a breaker and a single layer of three attempts, the same 100 requests in the test reach the failing service 10 times, and then the breaker opens. The dependency is still broken, though, and still needs fixing. Containment buys time for that repair.

## Assumptions about time and meaning

The Sequence Breaker is about out-of-order events, and it exploits an assumption so natural that I doubt many people notice making it: things arrive in the order they happened. Events for one order are placed, paid, cancelled. If they arrive as cancelled, placed, paid, and the consumer simply applies the latest arrival, a cancelled order comes back as a paid one.

You can partition by order id, or hold early messages until the missing ones show up. The second option has an unpleasant side, since one message that never arrives blocks everything behind it. So the defense brings its own bad day, and it needs a timeout and somebody's decision about what to do when the timeout fires.

The Schema Shifter is the breaking contract change. The version that worries me is the one that breaks nothing technically. The amount in my opening example is still a number, the consumer still parses it, and every value is wrong by a factor of one hundred. A schema check can confirm that a field is an integer. Whether the integer means euros or cents is knowledge held by people, and it leaves the producing team only if someone sends it.

Both cases are about things the sender knows and the receiver guesses. The sender knows the order of events and the unit of the amount. The message carries neither unless somebody decided to include it, and the receiver has no way to tell that it's guessing.

## The slow ones

For the last three, the bad day lasts more like a year.

Dr. Tight Coupling stands for tight coupling. The order service calls billing, stock and email directly, which is clear, easy to debug and quick to write. Then a loyalty service comes along, and the order service must change to accommodate it. Then another. At no point is one more direct call a poor decision. It's the smallest change available, every time.

The Spaghetti King is the same story seen from above, point-to-point links between many systems. Each link was requested by someone with a deadline. No one ever decided to have forty of them, to pick an example number, so there's no decision to go back and revisit.

Lord Distributed Monolith is what you get when services are split without splitting what they depend on. Separate repositories, separate pipelines, and a release that still has to happen in a fixed order on the same evening. You pay for the network and keep the lockstep. Adding events doesn't solve it if the boundaries are wrong, because services that need each other's data to do anything will need each other through a broker as well.

I think of these three as failures too, even though no alert fires. They're also the reason the other seven are hard to fix. When changing a contract requires five teams, the contract stays as it is, and so does the bug.

![Utility pole seen from below, wrapped in coils and crossings of black cables that run out in every direction against a pale sky](images/tangled-wires.jpg)

*Photo by [Charan S](https://unsplash.com/@aerialshooter) on [Unsplash](https://unsplash.com/photos/Op-YUQxHWKE)*

## Why knowing the list doesn't stop us

None of this is secret knowledge. The Enterprise Integration Patterns catalog has a page for [duplicate messages](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html), one for undeliverable messages and one for putting a stream back in sequence. People have been writing the answers down for a long time. I see a few reasons the failures persist anyway.

Our test environments are kind. The broker is up, there's one instance of everything, and messages arrive once and in order. So the code gets tested against the good day on every build, and against the bad day rarely, if at all. A green build then proves less than we'd like.

The cost also lands in a different place from the decision. The team that publishes without an outbox doesn't notice the missing event. The warehouse does. The team that adds a retry sees its own error rate go down, while the service underneath absorbs the extra calls. When the feedback goes to somebody else, a team can repeat the same decision for years and sincerely believe it works.

Then there's the way we talk about incidents. A postmortem often ends at the trigger: the broker was down for a minute. That's accurate, and it lets the design off the hook, because the broker will be down for a minute again. The useful finding is the sentence nobody wrote at design time: "we assumed the broker is always reachable after a commit."

I'd add one uncomfortable reason. Handling the bad day is extra work with nothing to show for it in a demo. A deduplication table looks like overhead right up to the first redelivery. I don't think people are careless when they skip it. They're responding to a deadline that is real and a failure that is still hypothetical.

## Asking about the bad day

So the change I'd make is modest. For each arrow in an integration diagram, ask what it assumes about the day, and write the answer next to the arrow.

- The process survives between the commit and the publish.
- Each message arrives once.
- Messages for the same order arrive in order.
- When the call fails, it recovers within a few attempts, and nobody above us is retrying too.
- The consumer reads this field the way we meant it.

Some of those assumptions are perfectly acceptable. If an event only refreshes a cache that expires in a minute, losing one is no drama, and an outbox would be waste. Written down, that's a decision. A year later, when someone starts billing from the same event, the note tells them the ground has shifted.

For the assumptions you can't accept, write the bad day as a test. It takes less than it sounds. In the repo a broken broker is a lambda that throws, and a redelivery is the same method called twice. All 21 tests run without a real broker. They won't tell you how your production broker behaves, but they do force the question of what your code does when the message comes back.

And I'd look at retries as a system property. Somebody should be able to say how many attempts a single user click can cause at the bottom of the call chain. If nobody can, that's the first thing I would go and find out.

## Where this view stops

"A reasonable decision that met a bad day" is a generous reading, and it doesn't fit everything. Some failures are plain bugs. Some come from decisions that were known to be bad and were taken anyway, and calling those reasonable would only be polite.

Ten is also an editorial number. I picked failure modes that show up in the integration between services, so the list says nothing about capacity, security, bad configuration or a database that runs out of disk. A team could defend against all ten and still have a terrible week.

The defenses aren't free either. Deduplication needs storage and a retention rule, a resequencer adds delay, and a breaker has thresholds somebody must tune. Putting everything in place on day one, in a small system with one team, would cost more than most of the failures it prevents. I'd start from the arrow that carries money, or the one that has already hurt, and leave the rest documented as accepted risk.

Finally, I'm arguing from mechanisms and from a small set of tests. I have no data on how often each of these happens in the industry, and I'd be wary of anyone who offers a neat percentage.

## The same ten ways

We keep failing in the same ways because we keep making the same sensible assumptions, and because the assumption is the one part of the design that never gets written down. Somebody knew that "this works as long as nothing restarts here", and it never reached the pull request.

I find that hopeful. If the failures were exotic, we'd need better tools or cleverer people. Familiar ones can be asked about by anyone in the room, on an ordinary afternoon, with a pen. The companion essay in this series covers the other cast, the ten patterns that answer these failures and what each of them costs.

What is the most reasonable decision you've seen turn into an incident? Tell me in the comments.

---

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
