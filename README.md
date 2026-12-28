# Integration Heroes and Villains

![Integration Heroes and Villains](docs/images/banner.png)

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-25-orange.svg)](examples/battles)
[![CI](https://github.com/wallaceespindola/integration-heroes-and-villains/actions/workflows/ci.yml/badge.svg)](https://github.com/wallaceespindola/integration-heroes-and-villains/actions/workflows/ci.yml)
[![Docs](https://github.com/wallaceespindola/integration-heroes-and-villains/actions/workflows/docs.yml/badge.svg)](https://github.com/wallaceespindola/integration-heroes-and-villains/actions/workflows/docs.yml)

Ten integration patterns as heroes, ten distributed-system failure modes as villains. The names make them easier to
remember; the content stays technical: what each pattern does, what it costs and what it does not solve.

Seven of the battles are runnable. Each test class reproduces a failure first, then shows the pattern stopping it.

## Heroes

| Hero | Pattern | Where it lives |
| --- | --- | --- |
| The Event Master | Event-Driven Architecture | In transit |
| The Gatekeeper | API Gateway | At the edge |
| The Multiplier | Publish/Subscribe | In transit |
| The Messenger | Message Queue | In transit |
| The Orchestrator | Saga | Inside the producer |
| The Circuit Guardian | Circuit Breaker | Inside the consumer |
| The Navigator | Content-Based Router | In transit |
| The Translator | Message Translator | Inside the consumer |
| The Deduplicator | Idempotent Consumer | Inside the consumer |
| The Outbox Warden | Transactional Outbox | Inside the producer |

![Map of the ten heroes: gateway at the edge, outbox and saga inside the producer, events, publish/subscribe, router and queue in transit, translator, idempotent consumer and circuit breaker inside the consumer](docs/diagrams/hero-map.png)

## Villains and runnable battles

| Villain | Failure mode | Countermeasure | Test |
| --- | --- | --- | --- |
| Dr. Tight Coupling | Direct dependencies | Events, publish/subscribe | [`MessageDevourerTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/MessageDevourerTest.java) (new subscriber) |
| The Cascade | Cascading failure | Circuit breaker, timeouts | [`RetryStormTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/RetryStormTest.java) |
| The Duplicator | Duplicate processing | Idempotent consumer | [`DuplicatorTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/DuplicatorTest.java) |
| The Message Devourer | Message loss | Durable storage, acknowledgements, dead letters | [`MessageDevourerTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/MessageDevourerTest.java) |
| Lord Distributed Monolith | Lockstep releases | Service boundaries | Design problem, no test |
| The Sequence Breaker | Out-of-order events | Resequencer, ordering by key | [`SequenceBreakerTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/SequenceBreakerTest.java) |
| Retry Storm | Uncontrolled retries | Backoff, jitter, limits, breaker | [`RetryStormTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/RetryStormTest.java) |
| The Spaghetti King | Point-to-point links | Broker and routing | [`MessageDevourerTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/MessageDevourerTest.java) (router) |
| The Schema Shifter | Breaking contracts | Translator, contract versioning | [`SchemaShifterTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/SchemaShifterTest.java) |
| The Double Dealer | Dual writes | Transactional outbox | [`DoubleDealerTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/DoubleDealerTest.java) |

The Orchestrator has its own battle against partial failure in
[`PartialFailureTest`](examples/battles/src/test/java/com/wallaceespindola/heroes/PartialFailureTest.java).

## Run it

You need JDK 25 and Maven. The database is in-memory H2, so there is no broker or container to start.

```bash
make test       # build and run the battles
make check      # Markdown lint, link check and tests
make diagrams   # re-render diagram sources to PNG
make slides     # export the talk to PDF and PPTX
```

The classes are small on purpose. Comments starting with `Simplified:` name what production code needs on top.

## Documentation

- [Universe and pattern reference](docs/context.md)
- [Glossary](docs/glossary.md)
- [Diagrams](docs/diagrams/)
- [Talk deck](docs/presentations/)

## Support

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-support-orange?logo=buy-me-a-coffee)](https://www.buymeacoffee.com/wallace.espindola)
[![Star on GitHub](https://img.shields.io/badge/Star%20on-GitHub-black?logo=github)](https://github.com/wallaceespindola/integration-heroes-and-villains)

![Stars](https://img.shields.io/github/stars/wallaceespindola/integration-heroes-and-villains?style=social)
![Forks](https://img.shields.io/github/forks/wallaceespindola/integration-heroes-and-villains?style=social)
![Watchers](https://img.shields.io/github/watchers/wallaceespindola/integration-heroes-and-villains?style=social)
![Issues](https://img.shields.io/github/issues/wallaceespindola/integration-heroes-and-villains)
![Last commit](https://img.shields.io/github/last-commit/wallaceespindola/integration-heroes-and-villains)

If a villain here looked familiar, a star helps others find it.

## Author

**Wallace Espindola**, Solution Architect

- Email: [wallace.espindola@gmail.com](mailto:wallace.espindola@gmail.com)
- LinkedIn: [linkedin.com/in/wallaceespindola](https://www.linkedin.com/in/wallaceespindola/)
- GitHub: [github.com/wallaceespindola](https://github.com/wallaceespindola/)

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for details.
