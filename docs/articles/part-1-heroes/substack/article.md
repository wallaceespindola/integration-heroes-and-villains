---
title: "Write the weakness next to the pattern"
platform: Substack
newsletter: Code & Coffee
author: Wallace Espindola
description: "A small habit for design notes: every time you name an integration pattern, write its weakness in the same sentence, and say who deals with it."
tags: [software-architecture, integration-patterns, transactional-outbox, java]
---

**Suggested subject line:** Write the weakness next to the pattern

*Preview text: One extra sentence for your next design note.*

---

# Write the weakness next to the pattern

![Banner](banner.png)

**TL;DR:** When a design note names an integration pattern, write the pattern's weakness in the same sentence and say who handles it. It takes a few minutes, and it turns up missing work, such as the idempotent consumer every outbox needs.

Hey folks,

Picture a design note for an order service. Halfway down the page there's a line that says "we'll use the outbox pattern to publish order events". Everyone in the review knows the pattern, somebody types "looks good", and the note is approved before the coffee is cold.

That sentence is correct, and it leaves something out. An outbox can deliver the same event twice. Somebody on the billing side has to be ready for that, and the note doesn't say so. The person who wrote it probably knew. The person who builds the billing consumer three sprints later may not.

I've been putting together a repo called [Integration Heroes and Villains](https://github.com/wallaceespindola/integration-heroes-and-villains), where ten integration patterns are cast as comic heroes. The part of the format I like most is that every hero must have a weakness, because a hero without one is a boring character. This issue is the coffee-length version of what that taught me about design notes. It covers the heroes only; the failure modes they fight get their own issue.

## One sentence, two halves

Whenever you write a pattern's name in a design note, finish the sentence with what the pattern costs and who picks up that cost.

Here's the order service line again, written that way:

> We'll use a transactional outbox to publish order events. It delivers at least once, so billing must skip message ids it has already processed. The billing team owns that check.

It's two sentences longer. The reviewer now has something to ask about: does the billing team know? Is the message id stable across redeliveries? Where are the processed ids stored, and when do they expire? The first version of the note raised none of those questions, and each of them is work somebody has to plan.

I'd put the weakness right there in the paragraph. A "Risks" section at the bottom is where these things usually go, and by the time a reader gets to it they've already agreed with the design.

## What the outbox weakness looks like in code

The outbox is a good one to practice on, because its weakness sits between two lines of code.

The Outbox Warden (the transactional outbox pattern) saves the event in the same database transaction as the order. A separate relay then reads the unpublished rows and sends them to the broker. This is the loop at the center of the relay, trimmed from `OutboxWarden.java` in the repo:

```java
for (Pending pending : batch) {
    broker.publish(pending.message());
    database.inTransaction(connection -> markPublished(connection, pending.seq()));
}
```

It publishes first and marks second. If the process dies between those two lines, the row is still unpublished, so the next run sends it again. Swap the lines and the same crash loses the event for good. Given the choice, I'll take the duplicate, since a consumer can recognize a duplicate and nobody can recognize an event that never arrived.

The pattern's own documentation says the same thing. The [transactional outbox page on microservices.io](https://microservices.io/patterns/data/transactional-outbox.html) lists it as an issue: "The Message relay might publish a message more than once." So the weakness is documented. It just gets left behind when we copy the pattern's name into our own notes.

On the other side stands The Deduplicator (the idempotent consumer). It stores the message id and the charge in one transaction, and when the same id shows up again it skips the work. The catalog of Enterprise Integration Patterns calls this an [Idempotent Receiver](https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html), "one that can safely receive the same message multiple times."

![Sequence diagram: the order service saves the order and the outbox row in one transaction, the Outbox Warden publishes message m-1 and crashes before marking it, publishes m-1 again after restart, and the Deduplicator in billing records the id with the charge and skips the duplicate](diagrams/outbox-to-consumer.png)

The repo has a test for each half. One crashes the relay after publishing and checks that two messages arrive with the same id. The other delivers the same message to billing twice and checks that there is one charge.

The Deduplicator has a weakness of its own, of course. It needs a stable message key, and its table of processed ids grows until something expires old rows. It also only protects effects in its own database. If billing calls an external card provider, you need that provider's idempotency key as well. So the note gets one more sentence, and I'd stop there. Follow the chain until the next weakness is one your team already handles, then go back to your coffee.

![A paper coffee cup next to a closed spiral notebook and a pen on a wooden table, with a leather sofa behind](images/coffee-notes.jpg)

*Photo by [Kelly Sikkema](https://unsplash.com/@kellysikkema) on [Unsplash](https://unsplash.com/photos/QPjK_efmcvI)*

## The other eight, ready to paste

You've met two of the ten. For the rest, here's the second half of the sentence, written so you can copy it into a note and adapt it. The character names are only a memory aid, so leave them out if your team would rather not have superheroes in the wiki.

- The Event Master (event-driven architecture): "Other services will see this change a bit later, and we have more moving parts to operate."
- The Gatekeeper (API gateway, the single entrance to your services): "All traffic goes through it, so it can become the bottleneck."
- The Multiplier (publish/subscribe): "One event reaches many subscribers, and following it end to end gets difficult."
- The Messenger (message queue): "When consumers fall behind, the backlog grows and customers wait."
- The Orchestrator (saga): "Two sagas can touch the same data at once, and every step needs a compensating action that the business agrees with."
- The Circuit Guardian (circuit breaker): "With the wrong thresholds it opens too early or too late."
- The Navigator (content-based router): "The routing rules pile up in one place, and somebody has to own them."
- The Translator (message translator): "The formats can match while the meaning doesn't, and each mapping needs maintenance."

The Orchestrator's line is the one I'd argue about longest in a review. It's easy to read "saga" as "distributed transaction with rollback", and the [saga page on microservices.io](https://microservices.io/patterns/data/saga.html) lists both the missing automatic rollback and the lack of isolation among the drawbacks. Cancelling a hotel booking is a business action. There may be a fee and an email to the customer, and a developer shouldn't be the only one deciding that.

If you read the list again, you'll notice that most of the weaknesses land on someone other than the person choosing the pattern. The producer team picks the outbox and the consumer team gets the duplicates. Whoever adds a queue may not be the one watching the backlog on a Sunday. That's why I want an owner in the sentence.

## Where it doesn't pay off

A weakness in every sentence can turn into boilerplate. If the same paragraph about eventual consistency shows up in forty design notes, people will learn to skip it, and you're back where you started with longer documents. Write the version that is specific to this system ("the order page may show the old status for a few seconds after payment") or leave it out.

Small changes don't need it either. Adding a field to an event or a consumer to an existing topic rarely deserves a design note, let alone an annotated one.

There's also a risk of talking yourself out of a good pattern. Every option on the table has a weakness, including the plain synchronous call you'd be going back to. (That one ties your availability to the other service's.) If you annotate the new pattern and leave the current design without a comment, the comparison isn't fair.

And sometimes the exercise tells you that you don't need the pattern at all. If losing an occasional event is acceptable, an outbox is a table and a relay you don't have to run. I'd count that as a good result for one sentence.

I should say that this is a habit I'm recommending on reasoning alone. I have no numbers showing that it prevents incidents, and I'm not sure how you'd measure it.

## Try this on Monday

You need one existing design note and about as long as it takes to drink a coffee.

1. Open the last design note your team approved and find every pattern name in it.
2. Next to each name, write its weakness in one sentence, in terms of your own system.
3. Add who handles it: a team, a component or a ticket number.
4. Where you can't name anyone, ask in the team channel. Those are the gaps you were looking for.
5. In the next review you attend, ask the question out loud once: "what does this one cost us, and who pays?"

Step 4 is the one to watch. If every weakness already has an owner, your notes are in better shape than you thought. If two or three don't, you've found them on paper, which is a cheap place to find them.

If you'd like to see the outbox and the consumer working together first, clone the repo and run `make test`. The examples are plain Java 25 with an in-memory database, and there's no broker to install.

## Wrapping up

So keep naming patterns in your design notes, and give each one a second sentence with its weakness and an owner. Start with the outbox if you have one, since the duplicate is easy to explain and easy to test, and add the others as they come up in real notes.

My question for you: which pattern in your system has a weakness that everybody knows and nobody has written down? Hit reply or drop a comment. I read every one.

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
