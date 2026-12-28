# The Integration Universe

## Concept

Ten superheroes and ten supervillains embody modern enterprise integration patterns, architectural responsibilities, and distributed-system failure modes.

The characters represent technology-independent concepts. Technologies such as Apache Kafka, RabbitMQ, and Apache Camel are their tools or equipment. The universe combines classical Enterprise Integration Patterns (EIP, Hohpe and Woolf) with modern architecture and resilience patterns. It is a curated top ten, not the EIP catalog: see Pattern Origins before calling a pattern an "EIP" in an article.

**Tagline:** Ten integration patterns. Ten superheroes. One distributed universe.

**Purpose:** An educational comic and LinkedIn series combining superhero storytelling, practical architectural scenarios, and technical takeaways.

## The Integration League — Superheroes

### 1. The Event Master

- **Pattern:** Event-Driven Architecture
- **Power:** Enables independent systems to communicate through events without knowing each other.
- **Technology:** Apache Kafka, Amazon EventBridge.
- **Weakness:** Operational complexity and eventual consistency.
- **Visual:** Black and crimson futuristic armor controlling streams of glowing data.
- **Quote:** “Everything begins with an event.”

### 2. The Gatekeeper

- **Pattern:** API (Application Programming Interface) Gateway
- **Power:** Provides a unified entrance to distributed services, controlling access and routing.
- **Technology:** Kong, Spring Cloud Gateway.
- **Weakness:** Becoming a bottleneck.
- **Visual:** Blue and silver armored guardian with an energy shield and digital portal.
- **Quote:** “One entrance. Infinite destinations.”

### 3. The Multiplier

- **Pattern:** Publish/Subscribe (EIP: Publish-Subscribe Channel)
- **Power:** Broadcasts a single message to multiple independent subscribers.
- **Technology:** RabbitMQ, Apache Kafka, Google Cloud Pub/Sub.
- **Weakness:** Difficult end-to-end traceability.
- **Visual:** Emerald-green hero multiplying glowing energy signals.
- **Quote:** “Send once. Reach everyone.”

### 4. The Messenger

- **Pattern:** Message Queue (EIP: Point-to-Point Channel)
- **Power:** Transfers messages asynchronously, buffers workloads and decouples producers from consumers.
- **Technology:** RabbitMQ, Amazon Simple Queue Service.
- **Weakness:** Backlogs and delivery delays.
- **Visual:** Golden-yellow futuristic speedster carrying glowing messages.
- **Quote:** “Your message will find its destination.”

### 5. The Orchestrator

- **Pattern:** Saga (orchestrated variant; sagas can also be choreographed through events)
- **Power:** Coordinates a sequence of local transactions and runs compensating actions when a step fails.
- **Technology:** Temporal, Camunda, Apache Camel (Saga EIP).
- **Weakness:** No isolation between concurrent sagas, and complex compensation and recovery scenarios.
- **Visual:** Purple-armored conductor coordinating interconnected holographic spheres.
- **Quote:** “No mission is complete until every step is complete.”

### 6. The Circuit Guardian

- **Pattern:** Circuit Breaker
- **Power:** Isolates failing services to prevent cascading failures.
- **Technology:** Resilience4j, Polly.
- **Weakness:** Incorrect failure thresholds.
- **Visual:** Orange-armored protector blocking destructive lightning with an energy shield.
- **Quote:** “One failure shall not destroy us all.”

### 7. The Navigator

- **Pattern:** Content-Based Router
- **Power:** Determines the correct destination for a message based on its content.
- **Technology:** Apache Camel, Spring Integration.
- **Weakness:** Complex routing rules and centralized bottlenecks.
- **Visual:** Teal futuristic hero navigating digital paths and portals.
- **Quote:** “Every message has a destination.”

### 8. The Translator

- **Pattern:** Message Translator
- **Power:** Enables incompatible systems to communicate by transforming data formats and structures.
- **Technology:** Apache Camel, MuleSoft.
- **Weakness:** Semantic mismatches and transformation maintenance.
- **Visual:** Silver shapeshifting hero transforming unfamiliar digital symbols.
- **Quote:** “Different languages. One understanding.”

### 9. The Deduplicator

- **Pattern:** Idempotent Consumer (EIP: Idempotent Receiver)
- **Power:** Makes processing the same message twice have the same effect as processing it once.
- **Technology:** Unique constraints in PostgreSQL, Redis, Apache Camel Idempotent Consumer.
- **Weakness:** Needs a stable message key, and deduplication state that grows and must expire.
- **Visual:** Ivory-and-indigo armored hero stamping each glowing message with a unique seal while identical copies dissolve.
- **Quote:** “I have seen you before.”

### 10. The Outbox Warden

- **Pattern:** Transactional Outbox
- **Power:** Prevents events from being lost between database transactions and message publication by recording the event atomically with the business update.
- **Technology:** Debezium, Apache Kafka, PostgreSQL.
- **Weakness:** Publication latency and at-least-once delivery, so consumers must be idempotent.
- **Visual:** White-and-red guardian protecting a digital vault of messages.
- **Quote:** “No event gets left behind.”

## Guest Heroes — Season 1

### The Event Chronicler

- **Pattern:** Event Sourcing
- **Power:** Reconstructs system state from historical events.
- **Technology:** KurrentDB (formerly EventStoreDB), Axon Framework.
- **Weakness:** Event evolution and replay complexity.
- **Visual:** Dark-blue cosmic hero manipulating historical holographic timelines.
- **Quote:** “The past holds every answer.”

### The Guardian of Order

- **Pattern:** Resequencer
- **Power:** Holds early messages and releases them in the correct sequence.
- **Technology:** Apache Camel Resequencer, Spring Integration Resequencer.
- **Weakness:** Buffering adds latency and memory use, and one missing message can block the rest.
- **Visual:** Bronze-and-white sentry aligning floating numbered tiles into one perfect line.
- **Quote:** “Everyone in turn.”

## League of Villains

### 1. Dr. Tight Coupling

- **Anti-pattern:** Tight Coupling
- **Evil power:** Makes systems so dependent on each other that a single change affects everyone.
- **Nemesis:** The Event Master.
- **Visual:** Evil scientist in a lab coat of fused circuit boards, chained to a ring of machines that all move when one moves.
- **Quote:** “If one falls, you all fall.”

### 2. The Cascade

- **Threat:** Cascading Failure
- **Evil power:** Transforms a single service failure into a system-wide catastrophe.
- **Nemesis:** The Circuit Guardian.
- **Visual:** Black-and-orange villain surrounded by collapsing digital dominoes.
- **Quote:** “It only takes one.”

### 3. The Duplicator

- **Threat:** Duplicate Message Processing
- **Evil power:** Repeats messages, triggering duplicate payments, orders and unintended transactions.
- **Nemesis:** The Deduplicator.
- **Weakness:** Idempotent Consumer (EIP: Idempotent Receiver).
- **Visual:** Purple villain multiplying into hundreds of holographic clones.
- **Quote:** “Why charge once when you can charge twice?”

### 4. The Message Devourer

- **Threat:** Message Loss
- **Evil power:** Makes critical events disappear without leaving a trace.
- **Nemesis:** The Outbox Warden.
- **Visual:** Gaunt creature with a torn mail-sack body and a glowing furnace mouth, swallowing sealed messages.
- **Quote:** “What was never delivered never happened.”

### 5. Lord Distributed Monolith

- **Anti-pattern:** Distributed Monolith
- **Evil power:** Creates the illusion of independent microservices while forcing them to deploy and operate together.
- **Nemesis:** The Event Master.
- **Visual:** Colossal stone-and-metal armored villain dominating a futuristic city.
- **Quote:** “Many services. One prison.”

### 6. The Sequence Breaker

- **Threat:** Out-of-Order Events
- **Evil power:** Rearranges the sequence of events, corrupting business state and workflows.
- **Nemesis:** The Guardian of Order (guest hero).
- **Weakness:** Resequencer, or ordering by partition key.
- **Visual:** Jagged amber-and-teal trickster shuffling numbered glowing tiles into the wrong order.
- **Quote:** “Who says the end cannot come before the beginning?”

### 7. Retry Storm

- **Anti-pattern:** Uncontrolled Retries
- **Evil power:** Multiplies failed requests until exhausted services collapse under the pressure.
- **Nemesis:** The Circuit Guardian.
- **Visual:** Red-and-white electric villain generating infinite feedback loops.
- **Quote:** “Again. Again. Again!”

### 8. The Spaghetti King

- **Anti-pattern:** Point-to-Point Integration Spaghetti
- **Evil power:** Creates countless unmanaged connections until the architecture becomes impossible to maintain.
- **Nemesis:** The Navigator.
- **Visual:** Monstrous mechanical octopus of tangled cables and networks.
- **Quote:** “Everything connects. Nothing makes sense.”

### 9. The Schema Shifter

- **Threat:** Breaking Contract Changes
- **Evil power:** Unexpectedly changes message structures, breaking unsuspecting consumers.
- **Nemesis:** The Translator.
- **Visual:** Shapeshifting digital villain corrupting data structures.
- **Quote:** “Yesterday's contract means nothing today.”

### 10. The Double Dealer

- **Anti-pattern:** Dual Writes
- **Evil power:** Allows a database transaction to succeed while its corresponding event publication fails, leaving systems inconsistent.
- **Nemesis:** The Outbox Warden.
- **Visual:** Smirking card dealer in a white suit handing out two contradictory glowing ledgers, one solid and one fading.
- **Quote:** “Two operations. Two different realities.”

## The Final Boss

### Emperor Entropy — The Architect of Chaos

- **Represents:** Uncontrolled technical debt and architectural erosion.
- **Strategy:** Encourages shortcuts, undocumented decisions, temporary workarounds, and unnecessary dependencies until systems destroy themselves.
- **Nemesis:** The entire Integration League.
- **Visual:** Cosmic technological dark emperor surrounded by broken networks, collapsing servers, and corrupted digital reality.
- **Quote:** “Don't worry. We'll fix it in the next sprint.”

## Pattern Origins

| Hero | Pattern | Origin |
|---|---|---|
| The Event Master | Event-Driven Architecture | Architectural style |
| The Gatekeeper | API Gateway | Microservices pattern |
| The Multiplier | Publish/Subscribe | EIP: Publish-Subscribe Channel |
| The Messenger | Message Queue | EIP: Point-to-Point Channel |
| The Orchestrator | Saga | Data consistency pattern |
| The Circuit Guardian | Circuit Breaker | Resilience pattern |
| The Navigator | Content-Based Router | EIP |
| The Translator | Message Translator | EIP |
| The Deduplicator | Idempotent Consumer | EIP: Idempotent Receiver |
| The Outbox Warden | Transactional Outbox | Data consistency pattern |

## The Ultimate Battles

| Villain | Nemesis | Countermeasure | What it does not solve |
|---|---|---|---|
| Dr. Tight Coupling | The Event Master | Event-Driven Architecture | Coupling to event schemas remains |
| The Cascade | The Circuit Guardian | Circuit Breaker, with timeouts and bulkheads | The original failure still needs fixing |
| The Duplicator | The Deduplicator | Idempotent Consumer | Needs a stable message key and deduplication state, or naturally idempotent operations |
| The Message Devourer | The Outbox Warden | Outbox on the producer side, plus durable storage, acknowledgements and dead-letter queues | The outbox alone does not protect the broker or the consumer |
| Lord Distributed Monolith | The Event Master | Service Autonomy: clear boundaries, own data, independent deployment | Events alone do not fix bad boundaries |
| The Sequence Breaker | The Guardian of Order | Resequencer or partition-key ordering | Global ordering is expensive and rarely needed |
| Retry Storm | The Circuit Guardian | Exponential Backoff and Jitter, retry limits, Circuit Breaker | Retrying non-idempotent operations is still unsafe |
| The Spaghetti King | The Navigator | Message Broker and Routing | Routing rules can become the new tangle |
| The Schema Shifter | The Translator | Schema Registry, Contract Versioning and contract tests | Compatible syntax can still hide changed meaning |
| The Double Dealer | The Outbox Warden | Transactional Outbox | Delivery is at least once, not exactly once |
| Emperor Entropy | The entire League | Architectural Governance and Continuous Improvement | Never finished: it is a practice, not a project |

## Season 1 — Proposed LinkedIn Series

| # | Episode | Hero | Villain | Takeaway |
|---|---|---|---|---|
| 1 | Event-Driven Architecture: Everything Begins with an Event | The Event Master | Dr. Tight Coupling | Producers should not know their consumers |
| 2 | Synchronous vs. Asynchronous: The Battle of Communication | The Messenger | Dr. Tight Coupling | Queues remove the need for both sides to be up at once |
| 3 | Saga: The Distributed Transaction War | The Orchestrator | Partial failure (no villain yet) | Compensation is a business action, not a rollback |
| 4 | Circuit Breaker: The Fall of the Cascade | The Circuit Guardian | The Cascade, Retry Storm | Fail fast, and retry with limits |
| 5 | Idempotency: The Clone Invasion | The Deduplicator | The Duplicator | Assume every message can arrive twice |
| 6 | Transactional Outbox: The Missing Event | The Outbox Warden | The Double Dealer, The Message Devourer | Record the event in the same transaction as the data |
| 7 | Event Sourcing: Rewriting History | The Event Chronicler | None (trade-off episode) | History is append-only; fix mistakes with new events |
| 8 | Choreography vs. Orchestration: The League Divided | The Event Master vs. The Orchestrator | None (hero vs. hero) | Choose by workflow complexity and need for visibility |
| 9 | Eventual Consistency: The Time Paradox | The Guardian of Order | The Sequence Breaker | Design for stale reads and late events |
| 10 | The Integration League: Saving the Distributed System | The entire League | Emperor Entropy | Patterns work in combination, under governance |

**Season 2 backlog (cast not yet featured):** The Gatekeeper, The Multiplier, The Navigator vs. The Spaghetti King, The Translator vs. The Schema Shifter, Lord Distributed Monolith.

Each episode can feature:

- An original superhero or supervillain illustration.
- A short comic strip or battle.
- A real-world architecture scenario.
- A concise explanation of the pattern, its trade-offs, and the technical takeaway.

## Launch Series — Two Parts

The first publication is a two-part overview, on every platform, from this one repository:

- **Part 1, the heroes:** ten integration patterns, what each one does and what it costs.
- **Part 2, the villains:** ten failure modes, how to recognize each one and what stops it.

Plan, angles and shared facts: [articles/SERIES_PLAN.md](articles/SERIES_PLAN.md). The episodes below follow later.

## Article Briefs — Season 1

Working material, not final text. Pick one title, keep the scenario fictional and labeled as such, and verify technical claims before publishing.

### Episode 1: Event-Driven Architecture

- **Title options:** “Event-Driven Architecture: Everything Begins with an Event” / “Stop Calling, Start Announcing”
- **Cast:** The Event Master vs. Dr. Tight Coupling
- **Description:** Introduces the universe and shows how publishing facts instead of calling services removes direct dependencies.
- **Scenario:** An order service calls billing, stock and email directly. Adding a loyalty service means changing and redeploying the order service.
- **Demo:** Publish `OrderPlaced`, then add a new consumer without touching the producer.
- **Diagram:** Direct calls vs. events, side by side.
- **When not to use, or limits:** The caller needs an immediate answer, or the system is small and has one team.

### Episode 2: Synchronous vs. Asynchronous

- **Title options:** “Synchronous vs. Asynchronous: The Battle of Communication” / “Do You Really Need the Answer Now?”
- **Cast:** The Messenger vs. Dr. Tight Coupling
- **Description:** A decision guide: what each style costs in latency, availability, consistency and debugging.
- **Scenario:** Checkout waits for a slow invoice service, so a slow invoice becomes a failed sale.
- **Demo:** Same use case twice: HTTP call, then queue with a worker.
- **Diagram:** Two sequence diagrams with the invoice service down.
- **When not to use, or limits:** Avoid queues for reads and for validation the user must see at once.

### Episode 3: Saga

- **Title options:** “Saga: The Distributed Transaction War” / “Undo Is a Business Decision”
- **Cast:** The Orchestrator vs. partial failure
- **Description:** Explains local transactions, compensating actions and why a saga is not a distributed ACID transaction.
- **Scenario:** A trip booking reserves the flight and the hotel, then the payment is declined.
- **Demo:** Orchestrated saga with a failing third step and its compensations.
- **Diagram:** State machine with success and compensation paths.
- **When not to use, or limits:** One database can hold the whole operation: use a local transaction.

### Episode 4: Circuit Breaker

- **Title options:** “Circuit Breaker: The Fall of the Cascade” / “When Retrying Makes It Worse”
- **Cast:** The Circuit Guardian vs. The Cascade and Retry Storm
- **Description:** Shows how slow dependencies exhaust callers, and how timeouts, limited retries and breakers work together.
- **Scenario:** A slow recommendation service uses up the threads of the product page, and client retries multiply the load.
- **Demo:** Resilience4j breaker with timeout, limited retry and fallback; force each state.
- **Diagram:** Closed, open and half-open state diagram.
- **When not to use, or limits:** Calls that are in-process, or where no fallback or fast failure is acceptable.

### Episode 5: Idempotency

- **Title options:** “Idempotency: The Clone Invasion” / “Assume Every Message Arrives Twice”
- **Cast:** The Deduplicator vs. The Duplicator
- **Description:** Covers why duplicates are normal with at-least-once delivery, and three ways to neutralize them.
- **Scenario:** A consumer charges a card and crashes before acknowledging, so the broker redelivers the payment message.
- **Demo:** Consumer with a processed-message table and a unique key, tested with duplicate delivery.
- **Diagram:** Redelivery sequence, with and without the deduplication check.
- **When not to use, or limits:** Operations that are already naturally idempotent need no extra store.

### Episode 6: Transactional Outbox

- **Title options:** “Transactional Outbox: The Missing Event” / “The Bug Between Commit and Publish”
- **Cast:** The Outbox Warden vs. The Double Dealer and The Message Devourer
- **Description:** Explains the dual-write problem and compares a polling publisher with change data capture.
- **Scenario:** The order is committed, the process dies before publishing, and the warehouse never ships.
- **Demo:** Outbox table with a polling publisher; mention Debezium as the change data capture option.
- **Diagram:** Dual write vs. outbox, with the crash point marked.
- **When not to use, or limits:** Losing an occasional event is acceptable, or the event log itself is the source of truth.

### Episode 7: Event Sourcing

- **Title options:** “Event Sourcing: Rewriting History” / “Your Database Forgets, Events Do Not”
- **Cast:** The Event Chronicler (trade-off episode)
- **Description:** Separates Event Sourcing from Event-Driven Architecture and is honest about the long-term cost.
- **Scenario:** A customer disputes an account balance and support can see only the current value, not how it got there.
- **Demo:** Account rebuilt from events, with a snapshot and one event version upgrade.
- **Diagram:** Event stream, projection and snapshot.
- **When not to use, or limits:** Simple CRUD, or an audit table would answer the question.

### Episode 8: Choreography vs. Orchestration

- **Title options:** “Choreography vs. Orchestration: The League Divided” / “Who Is in Charge of This Workflow?”
- **Cast:** The Event Master vs. The Orchestrator
- **Description:** Hero against hero: neither is wrong. Compares visibility, coupling and ease of change.
- **Scenario:** An order flow grows from three steps to nine, and nobody can say where a stuck order is.
- **Demo:** The same flow built both ways, then add one step to each and compare the changes.
- **Diagram:** The two flows side by side.
- **When not to use, or limits:** Choreography fits short flows; orchestration fits long flows with compensation. Many systems use both.

### Episode 9: Eventual Consistency

- **Title options:** “Eventual Consistency: The Time Paradox” / “Correct, Just Not Yet”
- **Cast:** The Guardian of Order vs. The Sequence Breaker
- **Description:** Covers stale reads, late events and ordering, and what to show the user in the meantime.
- **Scenario:** `OrderCancelled` arrives before `OrderPlaced`, and the read model shows a cancelled order as active.
- **Demo:** Consumer that uses a version number to detect gaps and ignore stale events; compare with partition-key ordering.
- **Diagram:** Timeline of produced order vs. arrival order.
- **When not to use, or limits:** Rules that must hold at every instant belong inside one transactional boundary.

### Episode 10: The Integration League

- **Title options:** “The Integration League: Saving the Distributed System” / “No Pattern Works Alone”
- **Cast:** The entire League vs. Emperor Entropy
- **Description:** Season finale: one system, all patterns, plus the governance that keeps them healthy.
- **Scenario:** Two years of shortcuts turn an order platform into a system nobody dares to change.
- **Demo:** Reference application that combines the outbox, idempotent consumer, saga and circuit breaker.
- **Diagram:** Full architecture map with each hero in position.
- **When not to use, or limits:** Do not adopt every pattern at once. Start from the failure you actually have.

## Article Options — Season 2

| Topic | Title option | Cast | Description |
|---|---|---|---|
| API Gateway | One Entrance, Infinite Destinations | The Gatekeeper | Routing, authentication and rate limits at the edge, and how to keep business logic out of the gateway. |
| Publish/Subscribe | Send Once, Reach Everyone | The Multiplier | Topics vs. queues, consumer groups, and tracing one message across many subscribers. |
| Content-Based Router | Untangling the Spaghetti | The Navigator vs. The Spaghetti King | Replacing point-to-point links with routing, without turning the router into the new bottleneck. |
| Message Translator | Yesterday's Contract | The Translator vs. The Schema Shifter | Schema evolution, compatibility modes, contract tests and canonical data models. |
| Service Autonomy | Many Services, One Prison | The Event Master vs. Lord Distributed Monolith | Symptoms of a distributed monolith, and when a modular monolith is the better choice. |
| Retry with Backoff and Jitter | Taming the Storm | The Retry Tamer vs. Retry Storm | Backoff, jitter, retry budgets, and which errors should never be retried. |
| Splitter and Aggregator | Divide, Process, Reunite | The Splitter and The Aggregator | Batch files and parallel processing: correlation, completion rules and missing parts. |
| Dead-Letter Queue | Where Failed Messages Go | New character needed | Poison messages, alerting, and safe replay. |

## Standalone Article Options

| Title option | Format | Description |
|---|---|---|
| Ten Integration Heroes Every Architect Should Know | Overview | One paragraph and one trade-off per hero; entry point to the series |
| Ten Villains Hiding in Your Distributed System | Overview | Symptom, cause and countermeasure per villain |
| Which Villain Is Attacking Your System? | Diagnostic | Starts from symptoms (double charges, stuck orders, lockstep deployments) and leads to a pattern |
| Hero Combos: Patterns That Need Each Other | Deep dive | Outbox with idempotent consumer, saga with outbox, retry with circuit breaker |
| When the Hero Is the Problem | Opinion | Patterns applied where a simple call or a single database was enough |

## Article Formats

| Format | Length | Best for | Angle |
|---|---|---|---|
| Story post | 200-300 words | LinkedIn feed | One villain, one symptom, one takeaway, one image |
| Narrative article | 900-1,300 words | LinkedIn Pulse, Medium, Substack | Story first, then the pattern and its trade-offs |
| Tutorial | 1,200-1,800 words | Dev.to, Hashnode, HackerNoon | Runnable demo, short introduction |
| Architecture deep dive | 1,800-2,500 words | InfoQ, DZone, JavaPro | Trade-offs, failure modes and alternatives; light on comic elements |

Lengths are planning targets, so check each platform's current rules. Give each platform its own title and angle.

## Article Structure

1. **Attack:** the villain appears as a concrete symptom.
2. **Diagnosis:** why the system allows it.
3. **Hero:** the pattern, with one diagram.
4. **Battle:** a short runnable example (Java 25), taken from `examples/battles`.
5. **Weakness:** costs, limits and when not to use it.
6. **Takeaway:** one sentence, then a link to the next episode.

**Suggested order:** publish the overview article first, then episodes 1 to 10. If time is short, start with episodes 4, 5 and 6: they stand alone and solve common problems.

## Future Characters and Expansion

| Character | Concept | Priority |
|---|---|---|
| The Event Chronicler | Event Sourcing (persistence pattern) | Guest hero in episode 7 |
| The Guardian of Order | Resequencer | Guest hero in episode 9; nemesis of The Sequence Breaker |
| The Retry Tamer | Retry with backoff and jitter | Later |
| The Aggregator | Aggregator | Later |
| The Splitter | Splitter Pattern | Later; pairs with The Aggregator |
| The Event Keeper | Durable event log and replay | Later; keep distinct from Event Sourcing |

**Merged into the core cast (same pattern, two characters):** The Archivist (Event Sourcing) into The Event Chronicler (guest hero), The Teleporter (Message Router) into The Navigator, The Silent Guardian (Transactional Outbox) into The Outbox Warden.

## Alternative Branding

- The Integration Universe
- The Integration League
- The Architecture League
- Keepers of the Event Stream
- The Distributed Heroes
- The Patternverse
- Architectural Heroes: Rise of the Events

## Creative Direction

Use original comic book characters with distinctive color palettes, silhouettes, powers, and personalities. Keep the technical concepts accurate: every power has limitations, and no pattern solves every problem. Use technologies as equipment rather than the identity of the characters so the universe stays vendor-independent and expandable.

## Renamed Characters

| Old name | New name | Reason |
|---|---|---|
| The Void | The Message Devourer | Marvel villain |
| The Sentinel | The Outbox Warden | Marvel's Sentinels |
| The Timekeeper | The Event Chronicler | Marvel's Time-Keepers |
| Chronos Chaos | The Sequence Breaker | DC villain Chronos |
| The Immortal | The Deduplicator | Character in Invincible |
| The Collector | The Aggregator | Marvel character |
| The Time Guardian | The Retry Tamer | Too close to the old Timekeeper name |

Use only the new names in articles, images and file names. A quick web search found no comic characters with the new names; that is not a trademark clearance.

## Technical Accuracy Rules for Articles

- Do not promise “exactly once” delivery. Say at-least-once delivery with idempotent processing, and state the scope of any exactly-once feature.
- Kafka guarantees order within a partition, not across a topic.
- Kafka is a distributed log, RabbitMQ is primarily a message broker. Do not present them as interchangeable.
- Asynchronous messaging removes temporal coupling, not schema or semantic coupling.
- A saga gives eventual consistency. It is not an ACID (Atomicity, Consistency, Isolation, Durability) transaction.
- Event Sourcing and Event-Driven Architecture are different patterns; neither requires the other.
- Sagas are not part of the Axon Framework 5 core (a legacy module exists for migration), so name the version if an article shows Axon sagas.
- Every article states when not to use the pattern.
- Do not invent metrics or incidents. Label fictional scenarios as fictional.

## Image Guidelines

- Use only original or licensed artwork. Do not use images found through web search.
- Paths: `docs/images/heroes/NN-name.png`, `docs/images/villains/NN-name.png`, `docs/images/boss/emperor-entropy.png`.
- Style: square modern comic illustration, bold ink outlines, cel shading, dramatic rim light, dark futuristic data-center city, no text or logos inside the image.
- Give every image alt text that names the character and the pattern.
