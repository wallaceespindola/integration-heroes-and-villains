# Series plan: integration heroes and villains

Two parts, nine platforms each, one repository and one talk. Part 1 covers the heroes (patterns), Part 2 the villains
(failure modes). Each article has its own title and angle, stands alone, shares no paragraph with another, and names
the other part in one sentence without a link (links are added after publication).

Sources of truth: [../context.md](../context.md) for names and trade-offs, `examples/battles` for code,
[../glossary.md](../glossary.md) for terms.

## Shared facts (verified in this repo)

- `make test` runs 20 JUnit tests in 7 classes on Java 25, H2 and Resilience4j 2.4.0. No broker is involved: the
  `Broker` interface is a lambda or a list in the tests.
- `RetryStormTest`: 100 requests with 3 immediate attempts in 2 layers produce 900 calls to the failing service. With
  the breaker (window 10, threshold 50%) and one 3-attempt retry, the same 100 requests produce 10 calls, then the
  breaker opens. These are counts from a deterministic test, not a benchmark.
- `DoubleDealerTest`: a dual write leaves 1 order and 0 events. With the outbox the event waits and is delivered later.
  A crash after publishing and before marking delivers twice, with the same message id.
- `DuplicatorTest`: a redelivery charges twice without the Deduplicator and once with it. A failed charge can be
  retried, because the id and the charge roll back together. This holds for effects in the same database; a call to an
  external card provider needs that provider's idempotency key.
- `SequenceBreakerTest`: cancelled, placed, paid arrives as "paid" when applied naively. The resequencer releases
  1, 2, 3. One missing message blocks the rest.
- `SchemaShifterTest`: 4990 minor units read with the old contract means 4,990.00 instead of 49.90.
- `MessageDevourerTest`: an unknown type vanishes with a plain map lookup; the Navigator sends it to dead letters. A
  new subscriber needs no producer change.
- `PartialFailureTest`: a declined payment undoes hotel, then flight.
- Not covered by code: The Gatekeeper, The Messenger, The Event Master as a full system, and Lord Distributed Monolith.

## Shared sources to cite

- Enterprise Integration Patterns: <https://www.enterpriseintegrationpatterns.com/patterns/messaging/toc.html>
- Idempotent Receiver: <https://www.enterpriseintegrationpatterns.com/patterns/messaging/IdempotentReceiver.html>
- Dead Letter Channel: <https://www.enterpriseintegrationpatterns.com/patterns/messaging/DeadLetterChannel.html>
- Transactional outbox: <https://microservices.io/patterns/data/transactional-outbox.html>
- Saga: <https://microservices.io/patterns/data/saga.html>
- Cloud design patterns: <https://learn.microsoft.com/en-us/azure/architecture/patterns/>
- Transient faults, jitter and retry budgets: <https://learn.microsoft.com/en-us/azure/architecture/best-practices/transient-faults>

## Part 1: the heroes

| Platform | Angle | Title | Code | Diagrams |
| --- | --- | --- | --- | --- |
| Dev.to | Hands-on tour, with a runnable test for most heroes | Meet ten integration patterns through tests you can run | `Multiplier`, `Navigator`, `Translator`, `Deduplicator` | hero-map |
| DZone | Reference architecture: where each pattern sits, its interfaces and failure modes | Ten integration patterns in practice: a reference architecture for an order platform | `OutboxWarden`, `Deduplicator`, `CircuitGuardian` | hero-map, outbox-to-consumer |
| Medium | Essay: naming patterns as characters makes their weaknesses easier to discuss | What if every integration pattern had a weakness we said out loud? | `Deduplicator.handle` at most | hero-map |
| LinkedIn | Which pattern first, and what each choice commits you to | Ten integration patterns, and the order I'd adopt them in | short `Navigator` or `OrderService` snippet | hero-map |
| Substack | Habit: put a pattern's weakness next to its name in every design note | Write the weakness next to the pattern | one short snippet | outbox-to-consumer |
| InfoQ | Analysis: how the core set moved from message routing to reliability | From Message Routing to Reliability: Ten Integration Patterns Reconsidered | none or one short call | own originals (JPEG) |
| JavaPro | Code walkthrough of the hero classes | Eight integration patterns in plain Java 25, tested without a broker | all hero classes | own originals |
| Hashnode | Build log: outbox plus idempotent consumer, and why each needs the other | How the outbox and the idempotent consumer really work together | `OutboxWarden`, `Deduplicator`, tests | outbox-to-consumer |
| HackerNoon | Contrarian: patterns are trade-offs with good marketing | Every integration pattern is a superhero with a day job | `CircuitGuardian`, `Orchestrator` | hero-map, breaker-states |

## Part 2: the villains

| Platform | Angle | Title | Code | Diagrams |
| --- | --- | --- | --- | --- |
| Dev.to | Reproduce each failure in a test, then fix it | Break your integration on purpose: villains as failing tests | `DuplicatorTest`, `DoubleDealerTest`, `RetryStormTest`, `SequenceBreakerTest` | symptom-triage |
| DZone | Failure-mode analysis: detection signals, containment and CI checks | Integration failure modes in practice: detection, containment and tests | `RetryStormTest`, `Navigator`, `GuardianOfOrder` | villain-map, symptom-triage |
| Medium | Essay: most incidents are ordinary design decisions meeting a bad day | Why do our distributed systems keep failing in the same ten ways? | one short snippet | villain-map |
| LinkedIn | Design review: the question that exposes each villain | Ten questions that expose a fragile integration design | short dual-write snippet | symptom-triage |
| Substack | Habit: pick one villain per week and look for it in your system | Go looking for one villain a week | `RetryStormTest` numbers | villain-map |
| InfoQ | Analysis: failure modes interact, and fixes move the problem | How Integration Failures Compound: Ten Failure Modes and Their Interactions | none or one short call | own originals (JPEG) |
| JavaPro | Test-design walkthrough: attack and defense tests | Testing for duplicates, lost events and retry storms in Java 25 | all test classes | own originals |
| Hashnode | Deep dive into retries: how 100 requests become 900 | How 100 requests become 900: retries under the hood | `RetryStormTest`, `CircuitGuardian` | breaker-states |
| HackerNoon | Story: a picture-this checkout scene where every component is green | Your dashboard is green and the customer paid twice | `DuplicatorTest`, `DoubleDealerTest` | dual-write-loss, symptom-triage |

## Talk

One deck for both parts: Integration Heroes and Villains. First half heroes, second half villains.

## Rules every article follows

- Read `AUTHOR_STYLE.md` in the `article-cross-writing` skill and the platform skill before drafting.
- Facts come only from this file, `docs/context.md`, the code, or a cited page that was actually read.
- Characters are a memory aid. Always pair the name with its pattern or failure mode on first use, and keep comic
  tone light. Medium, InfoQ, DZone and JavaPro use the names sparingly.
- Fictional scenarios are presented as examples, never as something that happened to the author.
- `Examples repository` line, footer and repository URL as in the skill:
  <https://github.com/wallaceespindola/integration-heroes-and-villains>
