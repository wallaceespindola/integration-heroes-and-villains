# Glossary

Every acronym used in this repository's Markdown files, with what it means here. Add a row when a new one appears.

| Acronym | Stands for | In this project |
| --- | --- | --- |
| ACID | Atomicity, consistency, isolation, durability | What a local database transaction gives and a saga does not |
| API | Application programming interface | The contract a service exposes; The Gatekeeper is an API gateway |
| CDC | Change data capture | Reading the database log to publish outbox rows, for example with Debezium |
| CI | Continuous integration | The pipeline that lints the docs and runs the battles |
| CPU | Central processing unit | One of the usual dashboard metrics that stay green while data is wrong |
| CQRS | Command query responsibility segregation | Separate write and read models, mentioned next to event sourcing |
| CRUD | Create, read, update, delete | Simple data handling where event sourcing rarely pays off |
| EIP | Enterprise Integration Patterns | The Hohpe and Woolf catalog; several heroes come from it |
| HTML | HyperText Markup Language | An export format of the talk |
| HTTP | Hypertext Transfer Protocol | The synchronous alternative to messaging |
| ID | Identifier | The stable message id used to recognize duplicates |
| IDE | Integrated development environment | Where you search for direct calls and dual writes |
| JDBC | Java Database Connectivity | How the examples talk to the database |
| JDK | Java Development Kit | Version 25 builds and runs the examples |
| JEP | JDK Enhancement Proposal | The documents that define Java features such as record patterns |
| MIT | Massachusetts Institute of Technology | The license of this repository |
| PDF | Portable Document Format | The talk format for Speaker Deck |
| PNG | Portable Network Graphics | The rendered format of the diagrams |
| PPTX | PowerPoint Open XML presentation | The editable format of the talk |
| SDK | Software development kit | A client library that may retry on its own, which adds a hidden retry layer |
| SQL | Structured Query Language | Used for the orders, outbox and processed message tables |
| TL;DR | Too long; didn't read | The short summary at the top of each article |

Not acronyms: H2 is the name of an in-memory database, DC is a comics publisher, and DM and TR appear only in
names, titles and report numbers.
