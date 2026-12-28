# Getting this deck into Google Slides

The deck is `integration-heroes-and-villains.pptx` (23 slides, 16:9, with speaker notes).

## Step 0: Get the file

- From a clone: `docs/presentations/integration-heroes-and-villains.pptx`.
- From GitHub without cloning: open [the file on GitHub](https://github.com/wallaceespindola/integration-heroes-and-villains/blob/main/docs/presentations/integration-heroes-and-villains.pptx) and click **Download raw file**.

## Option 1: Open it as a new Google Slides presentation

1. Go to [Google Slides](https://slides.google.com).
2. Click **Blank presentation**, then **File > Open** (or press Ctrl+O / Cmd+O).
3. Choose the **Upload** tab and drop `integration-heroes-and-villains.pptx` in.
4. When it opens, use **File > Save as Google Slides** so you edit a native copy, not the PPTX.

## Option 2: Add the slides to a deck you already have

1. Open your existing presentation in Google Slides.
2. Go to **File > Import slides**.
3. Choose the **Upload** tab and select `integration-heroes-and-villains.pptx`.
4. Pick **All** (or only the slides you want). Leave **Keep original theme** checked so the dark title slides and colors stay as designed.
5. Click **Import slides**. They're added after the slide you have selected.

## Option 3: Through Google Drive

1. Upload `integration-heroes-and-villains.pptx` to [Google Drive](https://drive.google.com) (**New > File upload**).
2. Right-click the file and choose **Open with > Google Slides**.
3. Use **File > Save as Google Slides** to convert it.

To have every PPTX convert automatically on upload, turn on **Drive settings > Convert uploads to Google Docs editor format**.

## After importing

- Speaker notes come along: **View > Show speaker notes**.
- The deck uses only Arial and Courier New, so fonts don't get substituted.
- Diagrams are PNG images, so they look the same as in PowerPoint.
- Check the table slides (5, 6, 14 and 15) once; row heights can shift slightly.
- To present: **Slideshow** (top right), or **Presenter view** from its dropdown to see your notes.

## Keynote

Open `integration-heroes-and-villains.pptx` in Keynote (**File > Open**). The slides and speaker notes come through; check the table slides (5, 6, 14 and 15) once.

## Speaker Deck

Speaker Deck takes PDF only. Sign in at [speakerdeck.com](https://speakerdeck.com), click **New Deck**, set visibility to **Only me** before choosing the file, upload `integration-heroes-and-villains.pdf`, fill in the fields below, then publish when ready. The PDF is exported from the Marp deck (`slides.md`) and has the same 23 slides.

- **Title:** Integration Heroes and Villains
- **Category:** Technology
- **Language:** English
- **Visibility:** Only me (switch to public after review)

**Description:**

```text
Placing an order takes one click, and then several systems need to know about it. Every link between them can be slow, duplicated, lost or late. Integration patterns answer those failures, and each pattern brings a cost of its own.

This talk gives ten patterns and ten failure modes a character, so they are easier to remember and discuss. The first half covers the heroes: what each pattern does and where it is weak. The second half covers the villains: how each failure shows up, and which test reproduces it in Java 25.

What the talk covers:
- Where each of the ten patterns sits, from the edge to the consumer
- The weakness of every pattern, next to its strength
- Why the transactional outbox and the idempotent consumer belong together
- Which pattern to adopt first
- Ten failure modes and what stops each one
- How two layers of retries turn 100 requests into 900 calls
- Out-of-order events and the cost of fixing the order
- Going from a symptom to its cause and countermeasure
- Writing failures as attack, defense and limit tests

Code and examples:
https://github.com/wallaceespindola/integration-heroes-and-villains

Speaker: Wallace Espindola, Solution Architect
Email: wallace.espindola@gmail.com
LinkedIn: https://www.linkedin.com/in/wallaceespindola/
GitHub: https://github.com/wallaceespindola/
More talks (Sessionize): https://sessionize.com/wallace-espindola/
All links: https://linktr.ee/wallace.espindola
Support my work: https://www.buymeacoffee.com/wallace.espindola
```

## Marp alternative (HTML / PDF)

`docs/presentations/slides.md` is a [Marp](https://marp.app) deck with speaker notes as HTML comments. Export it without PowerPoint:

```bash
# PDF (the Speaker Deck file) and the editable PPTX
make slides

# HTML
npx @marp-team/marp-cli docs/presentations/slides.md --allow-local-files -o docs/presentations/slides.html

# PPTX (Marp's own export, an alternative to the bundled one)
npx @marp-team/marp-cli docs/presentations/slides.md --pptx --allow-local-files -o docs/presentations/slides-marp.pptx
```

`--allow-local-files` lets Marp embed the diagram PNGs. If Marp cannot find a browser, point it at Chrome with `CHROME_PATH`.

## Diagrams

Sources live in `docs/presentations/diagrams/`, copied unchanged from the shared `docs/diagrams/`:

| Diagram | Source |
| --- | --- |
| Hero map | `hero-map.mmd` |
| Villain map | `villain-map.mmd` |
| Outbox to consumer | `outbox-to-consumer.puml` (includes `house-style.puml`) |
| Dual write loss | `dual-write-loss.puml` (includes `house-style.puml`) |
| Breaker states | `breaker-states.mmd` |
| Symptom triage | `symptom-triage.mmd` |

Render all of them with `make diagrams`.

---

Author: Wallace Espindola, Solution Architect, <wallace.espindola@gmail.com>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/> | GitHub: <https://github.com/wallaceespindola/>
Repo: <https://github.com/wallaceespindola/integration-heroes-and-villains>
