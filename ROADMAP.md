# Roadmap

The first public release is v0.1.0. v0.1.1 covers distribution notices, Desktop stability and upgrade verification, and waits for physical acceptance. Development of v0.2.0 starts with Project Gutenberg. Linux still needs physical acceptance. The roadmap records areas to investigate and dependencies to resolve. Scope and timing depend on evidence and contributor capacity.

## Available today

- Import and read supported TXT, EPUB, CBZ and PDF files. Resume with local reading positions and organize a local library.
- Search a small set of catalogs. Wikisource already checks discovery candidates, validates supported EPUB exports and offers an explicit check when needed. In v0.2.0 development, [Project Gutenberg](docs/GUTENBERG.md) can be searched, explored, read and kept offline through its official OPDS 2 service.
- Download eligible resources for offline reading. PDF processing is bounded and, on Desktop, runs in a separate process.

## Planned investigations

| Priority | Work | Dependencies and complexity |
| --- | --- | --- |
| Release readiness | Complete physical Android, Windows and Linux acceptance of v0.1.1 and verify the signed Android artifact. Then repeat it for v0.2.0 with its [own guide](docs/releases/V0_2_0_PHYSICAL_TESTS.md). | Device access, signing verification and evidence from the acceptance checklist. |
| High | Improve Wikisource detection of readable works. | Reproduce and track issue #40, then test rights rules and export quality across Spanish, Catalan and English editions. Medium to high. |
| Decision | Whether to offer the copyrighted books of Project Gutenberg, and how to show the terms of each one before its download. | The maintainer. The service does not include those terms in its catalog. |
| Follow-up | Expand content sources after evaluating rights, terms and acquisition paths. | A supported provider interface, attribution and real eligible samples. Provider-specific complexity. |
| Follow-up | Evaluate process isolation for PDF parsing and rendering on Android. | An isolated service, memory and startup costs, and tests on physical devices. High. |

## Ideas for evaluation

| Idea | Prerequisites |
| --- | --- |
| Reading statistics | Decide which measurements are useful and how to keep them local and avoid collecting unnecessary data. Existing progress and history provide a starting point. |
| Notes and highlights | Stable cross-format anchors, storage and migration tests. Current reading positions and selection are the starting point. |
| Custom OPDS catalogs | Reuse the current catalog model where possible. Evaluate trusted configuration, authentication and acquisition rules first. |
| Read-aloud | Platform speech APIs, accessible controls and position tracking. |
| Privacy-focused device sync | A transport and threat model, conflict handling, encryption, consent and recovery. High complexity. |

[Engineering history](docs/ROADMAP.md) · [Acceptance checklist](docs/releases/PHYSICAL_ACCEPTANCE_CHECKLIST.md) · [Issue #40](https://github.com/SirOtter0/INFINILECT/issues/40)
