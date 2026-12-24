# Cover-first design plan

Status: replaces the "open book" visual language. [APPLICATION_UI.md](APPLICATION_UI.md)
describes the resulting screens and their accessibility rules.

## The idea

A shelf of comics and books is already full of colour and lettering. The application
should be the wall behind it, and the cover being read should light that wall. Every
other surface stays neutral so that no interface colour competes with the artwork.

Mihon, Marvel's reader and Webtoon were references for structure and feel only: dense
shelves, large artwork for the current read, strong condensed titles, and controls that
leave while reading. No name, logo, colour scheme or artwork of theirs is used.

## Colour

| Name | Value | Meaning |
| --- | --- | --- |
| Paper | `#FFFFFF`, raised `#F2F2F4` | Light theme wall |
| Graphite | `#1B1C1F`, raised `#28292D` | Dark theme wall |
| Black | `#000000` | Behind comic pages, nothing else |
| Press magenta | `#C2005A`, on dark `#FF7FAE` | What can be pressed or is selected |
| Press yellow | `#FFC91F`, on paper `#9A6A00` | "You are here": reading progress, nothing else |
| Cover light | sampled from the current cover | The stage on Home and in details |

Magenta and yellow are the printing inks of a comic page. Each has one job, so a yellow
mark always answers "how far am I?" and a magenta one "what can I do?".

## Type

| Role | Typeface |
| --- | --- |
| Screen, section and publication titles, wordmark | Sofia Sans Condensed ExtraBold, sentence case |
| Controls, metadata and body text | Platform typeface |
| Lettering of generated book covers | Ibarra Real Nova |

Condensed titles keep long Spanish and Catalan names in two lines at 320 dp. Sofia Sans
covers Latin, Greek and Cyrillic; other scripts use the platform fallback.

## Layout

Content is left aligned. Covers are the only repeated element and are never placed
inside cards.

Home, phone. The stage runs to both edges and is lit by its first cover:

```
 INFINILECT                      [file+]
 Hello, Ana!
▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓
▓ Continue reading        View history ▓
▓ ┌─────────┐ Long title of the    ┌───▓
▓ │  cover  │ current read         │nex▓
▓ │   2:3   │ Author               │   ▓
▓ │         │ Page 12, 43% read    │   ▓
▓ └─────────┘ ━━━━━━━──────────     └───▓
▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓
 Recently added            View Library
 ┌─────┐ ┌─────┐ ┌─────┐ ┌──
 └─────┘ └─────┘ └─────┘ └──
 Title    Title    Title
```

Library, desktop. A slim rail leaves the width to covers; search, filters and order share
one row:

```
 INFINILECT                             [file+ Import local file]
 ┌────┐ [ Search                       ] [filter][sort][more]
 │Home│ (All)(Reading)(Completed)(Favourites)      12 publications
 │Lib │ ┌───┐ ┌───┐ ┌───┐ ┌───┐ ┌───┐ ┌───┐ ┌───┐
 │Hist│ │   │ │   │ │   │ │   │ │   │ │   │ │   │
 │Srch│ └━━─┘ └───┘ └━──┘ └───┘ └───┘ └━━━┘ └───┘
 │Set │ Title  Title  Title  Title  Title  Title  Title
 └────┘
```

Publication details. Same stage, then the reading action, then everything else:

```
▓ Publication details              Close ▓
▓ ┌─────────┐  Title                     ▓
▓ │  cover  │  Author                    ▓
▓ └─────────┘  43% read ━━━━━────        ▓
 [        Continue reading              ]
 (library)(download)(favourite)(organise)
 Synopsis …
```

Readers have one bar above and one below, with the page between them and no card,
gradient or cover light. Plain text keeps a 680 dp measure. The comic sheet offers modes
and page layouts as compact choices, so that all of them fit while it is half open.

## Principles

1. **The cover is the light.** The stage takes its colour from a 6 by 9 average of the
   bitmap already in memory. It makes no request, decode or cache entry. Pale cells lean
   on the colour that dominates the cover: dimming paper or a moon alone gives brown.
2. **Artwork is not annotated.** Titles sit below covers. Only progress, selection and
   saved state may touch them, along one edge.
3. **A missing cover is still a cover.** Publications without artwork get a two-ink one:
   halftone dots for comics, engraved lines for books and documents. Ink, second ink and
   focus vary with the publication identity.
4. **One bold thing per screen.** The stage, or the shelf. Settings, search controls and
   readers stay plain.
5. **Reading wins.** Controls leave the page, and nothing in a reader uses cover light.

## Checked against generic defaults

- The first draft paired near-black with one bright accent. That is a common template and
  close to Marvel's own look, so the walls became white and an evident grey, and colour
  moved into the covers.
- The previous slate blue and serif headings gave every screen the same cool tint, which
  fought with warm covers. Both are gone from the interface.
- A grid of rounded cards was rejected: a cover already has its own edge.
- The import control is a page with a turned corner and a plus sign. An arrow entering a
  frame is the usual symbol for signing in.
