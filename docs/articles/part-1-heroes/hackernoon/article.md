---
title: "Every integration pattern is a superhero with a day job"
platform: HackerNoon
author: Wallace Espindola
description: "Ten integration patterns, what each one costs after launch, and a look at the parts of a circuit breaker and a saga that never make the slide."
tldr: "Integration patterns get sold on their powers and paid for in operations. This story covers ten of them with the bill attached, then reads a circuit breaker and a saga in Java to find what they leave for you to handle."
tags: [software-architecture, design-patterns, microservices, distributed-systems, system-design, resilience, java, backend-development]
category: Software Engineering
original: yes
---

# Every integration pattern is a superhero with a day job

![Dark blue background with thin ribbons of pale light crossing at a bright point, and the words Capes cost extra on the left](banner.png)

Wallace Espindola, Solution Architect · [GitHub](https://github.com/wallaceespindola/) · [LinkedIn](https://www.linkedin.com/in/wallaceespindola/)

**TL;DR:** Integration patterns get sold on their powers and paid for in operations. This story covers ten of them with the bill attached, then reads a circuit breaker and a saga in Java to find what they leave for you to handle.

Picture an architecture review on a Tuesday afternoon. Someone shares a slide with a box labeled "Saga", and an arrow goes from it to a box labeled "Outbox". There's a circuit breaker in the corner, because there's always a circuit breaker in the corner. Everybody nods, the meeting ends nine minutes early and the design is approved.

Six months later, in the same made-up company, somebody is on call. The outbox table is large, the saga is stuck halfway through a booking and the breaker has been open since lunch because one threshold was copied from a tutorial. Nothing on that slide was wrong. It just left out who does the work once the applause stops.

My take is that patterns are trade-offs with good marketing. Each one fixes a real problem and hands you a smaller, weirder one to look after. That's usually a good deal, but you should read the contract before you sign it.

To keep the contract readable, I gave ten common patterns a comic-book name and a weakness. The cast and the runnable Java 25 examples live in the [integration-heroes-and-villains](https://github.com/wallaceespindola/integration-heroes-and-villains) repo. This is the heroes' half; the villains, meaning the failure modes they fight, get their own story.

## Meet the League, then meet the invoice

Here's where everybody works. An order comes in at the top and gets handled at the bottom:

![Map of ten patterns in four layers. At the edge: The Gatekeeper, API gateway. Inside the producer: The Outbox Warden, transactional outbox, and The Orchestrator, saga. In transit: The Event Master, events, The Multiplier, publish/subscribe, The Navigator, content-based router, and The Messenger, message queue. Inside the consumer: The Translator, message translator, The Deduplicator, idempotent consumer, and The Circuit Guardian, circuit breaker](diagrams/hero-map.png)

And here's the column that tends to go missing from the slide:

| Hero | Pattern | The power | The day job |
| --- | --- | --- | --- |
| The Event Master | Event-driven architecture | Systems react without knowing each other | Running the platform, explaining eventual consistency |
| The Gatekeeper | API gateway | One entrance to many services | Making sure the entrance isn't the bottleneck |
| The Multiplier | Publish/subscribe | One message, many subscribers | Tracing where that message went |
| The Messenger | Message queue | Buffers work, decouples both sides | Watching the backlog grow |
| The Orchestrator | Saga | Undoes finished steps when a later one fails | Compensation, recovery, no isolation |
| The Circuit Guardian | Circuit breaker | Stops calling what's already failing | Tuning thresholds |
| The Navigator | Content-based router | Sends each message to the right place | Untangling the routing rules |
| The Translator | Message translator | Makes two formats agree | Keeping up when the meaning changes |
| The Deduplicator | Idempotent consumer | Processing twice has the effect of once | Stable ids, plus state that must expire |
| The Outbox Warden | Transactional outbox | Saves the event with the data | Publishing lag and duplicates |

Look at the last two rows. The Outbox Warden's day job includes duplicates, so it needs The Deduplicator on the other end. The [transactional outbox page on microservices.io](https://microservices.io/patterns/data/transactional-outbox.html) says so directly: the relay might publish a message more than once, so the consumer must be idempotent. You ordered one hero and the invoice lists two.

The table is the summary. For two of these I'd rather open the source, because the interesting parts are the lines that aren't there.

## The Circuit Guardian: ten calls, then a nap

A circuit breaker watches calls to a dependency. When too many fail, it stops making them for a while, then lets a few through to see if things got better.

![State diagram of a circuit breaker. Closed lets calls through and moves to open when the failure rate reaches the threshold. Open fails fast with a fallback and moves to half-open when the wait time is over. Half-open allows a few trial calls, returning to closed if they succeed and to open if they fail](diagrams/breaker-states.png)

This is the setup from the repo's `CircuitGuardian`, trimmed to the constructor and the call. It uses Resilience4j:

```java
    public CircuitGuardian(String dependency) {
        breaker = CircuitBreaker.of(dependency, CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build());
        retry = Retry.of(dependency, RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(IntervalFunction.ofExponentialRandomBackoff(Duration.ofMillis(10), 2.0, 0.5))
                .ignoreExceptions(CallNotPermittedException.class)
                .build());
    }

    public <T> T call(Supplier<T> remoteCall, Supplier<T> fallback) {
        try {
            return Retry.decorateSupplier(retry, CircuitBreaker.decorateSupplier(breaker, remoteCall)).get();
        } catch (RuntimeException failedOrOpen) {
            return fallback.get();
        }
    }
```

The power is easy to show. `RetryStormTest` sends 100 requests at a service that always fails. Three immediate attempts in each of two layers produce 900 calls. Through the guardian, the same 100 requests produce 10 calls, and then the breaker opens. (Those are counts from a deterministic test. Your production traffic will have its own opinions.)

Now the day job. That config has eight numbers in it, and every one is a guess until you've seen real traffic:

- With `minimumNumberOfCalls(10)`, a dependency you call once an hour can be dead for most of the morning before the breaker has enough data to form a view, even with the retries counting as calls.
- With a window of 10 and a threshold of 50%, five bad calls out of ten are enough to cut off a service that's having a hiccup.
- Thirty seconds open is a shrug for a recommendations widget. For checkout it's a long time.

Then there's the `catch`. It takes any `RuntimeException`, so a null pointer bug in your own mapping code also comes back as a polite fallback. The user sees bestsellers, the test is green and your bug has found a lovely place to live. If you copy this class, log and count what you swallow.

The original failure is also still there. A breaker buys the sick service some quiet. Somebody has to use that quiet to fix it.

![Control room with a brown swivel chair at a pale green desk, a wall of labeled dials, thick bundles of cable and a yellow high-voltage warning sign](images/control-room.jpg)

*Photo by [Rita Daisy](https://unsplash.com/@da_daisy) on [Unsplash](https://unsplash.com/photos/8oX9HXeiNoo)*

## The Orchestrator: undo is a feature you have to write

A saga runs a business operation as a chain of local transactions. If step three fails, it runs compensating actions for steps two and one. Think flight, hotel, payment, and then the card gets declined.

The repo's `Orchestrator` fits on a phone screen:

```java
    // Simplified: state lives in memory; a real saga persists it (Temporal, Camunda) to survive a crash
    public boolean run(List<Step> steps) {
        var completed = new ArrayDeque<Step>();
        for (Step step : steps) {
            try {
                step.action().run();
                completed.push(step);
            } catch (RuntimeException failure) {
                completed.forEach(done -> done.compensation().run());
                return false;
            }
        }
        return true;
    }
```

`PartialFailureTest` declines the payment and checks the log: do flight, do hotel, undo hotel, undo flight. It's tidy enough to put on a slide, so let's be rude to it.

**What if the process dies between the hotel and the payment?** `completed` lives in memory, so the list of things to undo dies too. The comment admits it. Persisting that state is most of what you get from a workflow engine.

**What if "undo hotel" throws?** The exception leaves the loop, and the flight never gets its compensation. You now have a customer with a plane ticket and nowhere to sleep. Real compensations need retries, which means they need to be safe to repeat, which means The Deduplicator is back on the invoice.

**What if the payment timed out but went through?** The failing step isn't in `completed`, so nobody refunds it. A timeout means "I don't know", and this code reads it as "no".

There's also a problem no loop can show. [The saga page on microservices.io](https://microservices.io/patterns/data/saga.html) lists the lack of isolation as a drawback: sagas run concurrently, and they can see each other's half-finished work. Between "do hotel" and "undo hotel", that last room looks sold to everyone else.

None of this makes sagas a bad idea. If the steps live in different services with their own databases, you need something like it. But "we'll add a saga" is a sentence with a backlog inside.

## When the hero should stay home

Sometimes the cheapest pattern is the one you skip. I'd leave the cape in the closet here:

| Situation | Skip | Do this |
| --- | --- | --- |
| One database holds the whole operation | The Orchestrator | A local transaction, with rollback built in |
| The caller needs the answer now | The Messenger | A direct call; nobody wants to queue for a validation error |
| Small system, one team | The Event Master | A method call, since the producer and the consumer are both you |
| Repeating the operation is harmless | The Deduplicator | Nothing; "shipped" set twice is still shipped |

Ownership is the other test. A dead-letter queue with no reader is a very organized way to lose messages.

The opposite mistake exists too. Skipping the outbox because "the broker is never down" is also a trade, and you pay for that one with missing events.

## Interview the hero before you hire it

For the next design review, I'd add one line under each pattern on the slide, and it has to answer three things: what new failure this brings, who watches for it and which second pattern it drags in.

For the outbox that might read: "Duplicates after a relay crash. Orders team watches the unpublished row count. Needs idempotent consumers." It takes a minute to write, and it's much harder to nod through.

If the line is hard to fill in, talk about that before anything else in the meeting. It's a cheap conversation while the design is still a slide.

## Wrapping up

All ten patterns earn their place somewhere. The Circuit Guardian turned 900 calls into 10 in that test, and The Orchestrator did undo the hotel. They also need tuning, storage, monitoring and an owner, and that part starts the day after launch.

So pick the hero for the failure you actually have, and write its day job next to its name. Which pattern in your system has the biggest gap between how it looked on the slide and what it takes to run?

**Examples repository:** <https://github.com/wallaceespindola/integration-heroes-and-villains>

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect

GitHub: <https://github.com/wallaceespindola/><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/><br>
Speaker Deck: <https://speakerdeck.com/wallacese>
