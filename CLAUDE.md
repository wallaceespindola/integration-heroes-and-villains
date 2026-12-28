# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this repo is

A two-part content series: ten integration patterns as heroes (Part 1) and ten failure modes as villains (Part 2),
with tested Java 25 examples, diagrams, articles and one talk. Both parts live here and link this one repository.
`docs/context.md` is the source of truth for names, patterns and trade-offs; `examples/battles` is the source of
truth for code. Articles quote both and never diverge from them.

## Layout

- `examples/battles/`: plain Java 25, H2 and Resilience4j. One test class per villain, `attack...` then `defense...`.
- `docs/context.md`, `docs/glossary.md`: universe reference and every acronym used in the docs.
- `docs/diagrams/`: canonical diagram sources and PNGs. Article copies are derived from these.
- `docs/articles/SERIES_PLAN.md`: angles, titles and shared facts for all articles.
- `docs/articles/part-1-heroes/<platform>/`, `docs/articles/part-2-villains/<platform>/`: `article.md`, banner,
  `diagrams/`, `images/`.
- `docs/presentations/`: one talk covering both parts.

## Commands

```bash
make test       # mvn -B verify in examples/battles
make check      # lint, links and tests
make diagrams   # render .puml and .mmd to PNG
make slides     # PDF and PPTX
scripts/check_part.sh part-1-heroes   # series checks for one part (needs the author's article skills)
```

## Conventions

- Sentence-case headings, no em dashes, no invented numbers or anecdotes, never the author's employer.
- Use the current character names only (see "Renamed Characters" in `docs/context.md`).
- Say "at-least-once delivery with idempotent processing", never promise exactly-once delivery.
- Add new acronyms to `docs/glossary.md`.
