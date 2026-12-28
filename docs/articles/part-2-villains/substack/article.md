---
title: "Go looking for one villain a week"
platform: Substack
newsletter: Code & Coffee
author: Wallace Espindola
description: "Pick one integration failure mode per week, spend half an hour looking for it in your own system, and write down what you find. Start with retries."
tags: [distributed-systems, resilience, integration-patterns, java]
---

**Suggested subject line:** Go looking for one villain a week

*Preview text: Half an hour, one failure mode, your own code.*

---

# Go looking for one villain a week

![Gold and pink light ribbons crossing at a bright point on a dark blue background, with the words Hunt one weekly](banner.png)

**TL;DR:** Pick one integration failure mode a week and spend half an hour looking for it in your own system. Start with retries: in a small test, 100 requests became 900 calls because two layers each tried three times.

Hi everyone,

Try a small sum with me. A service is down. Your client library tries each call three times, which seems reasonable. The service that uses the library also tries three times, because somebody else thought that was reasonable too. A hundred requests come in. How many calls hit the service that is already on the floor?

Nine hundred. I have a test that counts them, and we'll get to it in a minute.

Neither team did anything odd there. Each retry passes its own code review, and you only see the multiplication if you go looking for it across both layers. It's easy to put off until an incident does the looking for you. So this issue is about going first, in small doses: one failure mode per week, half an hour, in your own code.

To make them easier to remember, I cast ten failure modes as comic villains in a repo, [Integration Heroes and Villains](https://github.com/wallaceespindola/integration-heroes-and-villains). This issue is only about the villains. The patterns that beat them get a separate one.

## Week one: Retry Storm

I'd start with Retry Storm (uncontrolled retries), because it's quick to find and the arithmetic is hard to argue with. Here's the attack, trimmed from `RetryStormTest` in the repo. `retryThreeTimes` does what its name says, with no waiting between attempts:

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

`REQUESTS` is 100. Three attempts inside three attempts is nine calls per request, and every one of those requests fails anyway.

Microsoft's guide to [transient fault handling](https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults) uses the same example, a retry count of three on two calls in a row adding up to nine attempts. It recommends avoiding duplicated layers of retry code in most cases.

The defense in the same test class keeps one retry layer of three attempts, adds a growing and slightly random wait between them, and puts a circuit breaker around each attempt. The breaker looks at the last 10 calls and opens when at least half have failed. The same 100 requests now produce 10 calls. The breaker opens during the fourth request, and everyone after that gets a fallback answer (a list of bestsellers) without touching the broken service.

Those are counts from a deterministic test where the service always fails. Your numbers will differ, and a breaker that has opened still leaves you with a broken service to fix. But 900 against 10 is enough to make me want to know how many retry layers I have.

So here's the hunt. Pick one outbound call that matters. Follow it from the user's click to the last service, and write down every place that retries: the browser or mobile app, the gateway, the HTTP client, the framework annotation, the message listener. Multiply the numbers. If you can't find one of the values, write "default" and look up what the default is.

![An open spiral notebook with blank pages and a pencil, next to a cup of milky coffee on a grey surface](images/notebook.jpg)

*Photo by [Ashley West Edwards](https://unsplash.com/@ashleywedwards) on [Unsplash](https://unsplash.com/photos/AjcVTjCz310)*

## Nine more weeks, by where they hide

After the first week, pick by location. The map below sorts the ten villains by the part of the system where I'd go looking for them.

![Map of ten villains by location: dual writes and tight coupling inside the producer; message loss, out-of-order events, point-to-point links and breaking contracts in transit; duplicate processing, uncontrolled retries and cascading failure inside the consumer; and the distributed monolith across the whole system](diagrams/villain-map.png)

### Inside the producer

The Double Dealer (dual writes) is a search you can do in the IDE. Look for code that saves to the database and then publishes a message, as two separate steps. If the publish fails, you have an order and no event. In the repo's test that leaves exactly one order and zero events, and nothing in the database says anything is missing.

Dr. Tight Coupling (tight coupling, where one change affects everyone) shows up in your recent pull requests. Take the last new feature that needed to know about orders, say a loyalty program, and check whether the order service had to change to support it.

### In transit

For The Message Devourer (message loss), send a message with a type nobody handles to a test environment, then try to find it. You're hoping it turns up in a [dead letter channel](https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html), the place where a messaging system puts what it cannot deliver. If it's there, ask one more question: who reads that queue?

The Sequence Breaker (out-of-order events) needs a thought experiment. Take three events for one order, placed, paid and cancelled, and imagine the cancellation arriving first. What status does your consumer end up with? In the repo's version, code that applies events as they arrive finishes with a cancelled order marked as paid. If you use Kafka, remember that order is guaranteed within a partition and stops there, so check which key you publish with.

The Spaghetti King (point-to-point integration spaghetti) only needs a whiteboard. Ask two people to draw every connection to one service, separately, and compare the drawings.

The Schema Shifter (breaking contract changes) is the sneaky one, because the message can still parse. Say a producer changes an amount from 49.90 to 4990, now in cents. A consumer still on the old contract reads 4,990.00 and carries on. Go through one event you consume and write down the unit, currency and time zone of each field. Where you had to guess, you've found the spot.

### Inside the consumer

For The Duplicator (duplicate message processing), deliver the same message twice in a test and count the effects. This one is worth automating, since it's a few lines and it keeps answering the question after you've moved on.

The Cascade (cascading failure) begins with a slow dependency and callers that wait for it. Search for outbound calls with no explicit timeout. The Microsoft guide linked above wants a timeout on every outbound call before you add any retry logic, which is a good order to work in.

### Across the whole system

Lord Distributed Monolith (many services that must be deployed together) won't be in any single repository. Open your release history and look for services that always ship on the same day. My repo has no test for this one, because the evidence is in your calendar and in who has to be on the release call.

## Keep the hunt small

I'd hold on to a few rules, mostly to stop this from turning into a project.

Look for one villain at a time. If you're checking retries and you spot a dual write, note it down for its own week and carry on. Following every thread is how half an hour becomes an afternoon, and then you won't do it again.

Write down what you found even when you found nothing. "Checked the payment call, one retry layer, three attempts, timeout of two seconds" is useful to the next person who wonders, and it takes a minute. One shared page with a date, a villain and two lines is plenty.

Keep finding and fixing apart. The half hour ends with a note or a ticket, and the ticket competes with everything else in the backlog on its merits. Some findings deserve to lose that contest. A duplicate that sends a second "your report is ready" email is a different conversation from one that charges a card.

And look in your own code first. Showing up at another team's door with a comic villain and a list of their problems is a good way to never be invited back.

## When I wouldn't bother

If you have one application and one database, most of this cast has nowhere to hide. Check your timeouts on external calls, enjoy your simple architecture and read something else this week.

The hunt also isn't a replacement for monitoring. It tells you where a failure could happen, and only production can tell you that it's happening now. Reading code misses things too. Retry settings can live in infrastructure configuration you don't own, and a broker's behavior under load won't show up in a search.

Fixes have their own bill. Remove a dual write with an outbox and you get at-least-once delivery, which means The Duplicator moves to the top of your list. Put events back in order with a buffer and one missing message can hold up the rest. I'd check what a fix brings with it before opening the ticket.

Finally, I have no data on how many problems a routine like this finds per week. It's a cheap habit that I think is worth trying, and if three weeks in a row turn up nothing, make it monthly.

## Your first half hour

1. Put 30 minutes in your calendar this week and name the villain in the title. Mine would say "Retry Storm, payment call".
2. Choose one flow that would hurt if it failed. Checkout is a good default.
3. Trace it and write down the number of attempts at each layer, then multiply.
4. Compare the result with what the last service in the chain could take on a bad day. If you don't know, that's a finding too.
5. Write two lines on a shared page, open a ticket if it deserves one, and choose next week's villain.

To see the villains misbehave somewhere safe first, clone the repo and run `make test`. It runs 20 small tests on Java 25 with no broker to install. The ones that begin with `attack` show the damage and the ones that begin with `defense` show what stops it. Two more begin with `limit`, and they show what the fix still leaves open.

## See you next week

Ten villains at one a week is about one quarter, for roughly five hours of work in total. You won't have fixed everything by then. You will know which of the ten you have, and that makes the next planning discussion a lot more concrete.

So which one are you going after first, and where do you expect to find it? Hit reply and tell me, or leave a comment. I read them all, and I'm curious whether retries win.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
