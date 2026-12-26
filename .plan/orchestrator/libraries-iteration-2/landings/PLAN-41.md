# Landing analysis: PLAN-41, the person directory holds what it claims about erasures and authors

epic: libraries-iteration-2
workstream: WS-08
pr: #259

- Pull request: #259, merged through the merge queue as `0e8a3cf7` on 2026-12-26 18:46 UTC (head `12b63a05`, 23 files,
  +1107 / −197, one PR).
- Run: `/land-spec`, runbook lane `rb-41-persons-erasure-and-authors`, Fable 5.2 and Opus 5.6, effort not named, plugin
  0.1.2338. Landing message `rb-41-persons-erasure-and-authors-001` (landing-check: complete except `total_tokens`,
  sent as `unknown`).
- Re-read at 2026-12-26 19:17 UTC, after the merge: 0 unresolved threads; on the merge commit `build (25)`,
  `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard pass. `review-gate` counts 2 review-body
  findings and reads 0 as handled after the merge, so the lane's `2 of 2` is not re-verified. Sonar: the analysed
  revision is the head; the count is `undecidable` after the merge, so the lane's `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`D/` = `git-directory/src/main/java/de/cuioss/git/document/directory/`; at `0e8a3cf7`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | An unreadable list of erasures says nothing about a pseudonym (DIR-A-2) | shipped-as-specified | `D/PersonIndex.java:372-408`, `D/GitPersonDirectory.java:1067-1073`; `UnreadableErasuresTest.java:151`, `:186`, `:222`, `:260` |
| 2 | Every attested write requires an author with a bound entry (DIR-A-4) | shipped-as-specified | `D/GitPersonDirectory.java:2050`, `:2182`, `:2463`, `:3175`; `ErasedAuthorTest.java:149` |
| 3 | The documents say what links a new pseudonym to an erased one (DIR-A-3) | shipped-as-specified | design, usage, extending, Javadoc, two concepts; `ErasureTest.java:461` |
| 4 | The confirmation says what it cannot change (DIR-A-8) | shipped, with m1 | `doc/concepts/directory-and-catalogs.adoc:647-678`, `git-directory/doc/usage.adoc`; `ConfirmationTest.java:266` |
| 5 | Documents | shipped, with m2 | four `*Fixed:*` lines, the README of the report, the correction of DIR-B-4, `AGENTS.md` |

Every touched file is explained; none lies below another module.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. It reports one `git grep`
without a path, which printed lines of the ledger, and no write. Verdict: **layer 1 sound; layer 2 implemented; layer 3
no blocker, no major, three minors.** The orchestrator read the source diff itself and re-read the minors at their lines.

### Layer 1 — Specified

- The four OBSERVED claims held at `42930eac`. The hypothesis is settled: `entry` answers `UNAVAILABLE` within the
  contract (`PersonDirectory.java:82-87`), so no owner question was needed.
- Two sentences of the spec were imprecise: `pseudonym` never read `erasures.yaml` (only the save step of `create`
  does), and a reader of a content repository sees no link only where that repository never held person entries. The
  documents state the second one correctly.

### Layer 2 — Implemented

- Every Done-when a reading can settle is met by a test that can fail. The directory and the submodule at the path of
  `erasures.yaml` are claimed by the design, but only the symbolic link is tested.
- Run-only conditions are not shown by reading; CI is green on the merge commit.

### Layer 3 — Correct

- No definite `NOT_FOUND` for any broken form of the file; empty and comments-only record nobody by design.
- One broken item stops nothing that succeeded before. A save that newly enters an unknown pseudonym is `UNAVAILABLE`
  instead of a violation meanwhile, and a message to one is reported `UNAVAILABLE` instead of `UNKNOWN_RECIPIENT`; the
  guides of `git-forms` and `git-messaging` do not say it (info).

### Conformance to the Project's Own Rules

All rules the leaf could read conform.

## Minors

- m1 `doc/concepts/directory-and-catalogs.adoc:663-664`, `git-directory/doc/usage.adoc:609-611`: a single administrator
  is said to need a second one to replace their own entry. Not so when they prefill first and erase afterwards. A false
  claim: PLAN-44, deliverable 3.
- m2 `git-directory/doc/usage.adoc:510-511`: "no write is ever authored under a pseudonym that names no entry" (older),
  and "an erased author writes nothing" in the concept. A document save on an instance that has not fetched is;
  `design.adoc:911-914` says so. A false claim: PLAN-44, deliverable 3.
- m3 `D/PersonSave.java:835-839`: `create` and `erase` take a directory or a submodule at the path of `erasures.yaml`
  for "no file", while `entry` takes it for unreadable; `erase` then replaces it. A contrived input; the behaviour is
  older, the disagreement with the read is new. PLAN-44, deliverable 3.
- info: the check of the author before the save has no test of its own for `erase` and `confirm` (the check on the tip
  refuses the same call); the class Javadoc of `PersonIndex` counts a duplicate item among the broken ones.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear.
- Reviews: a fresh review agent in the run (8 should-fix, 5 nits), Sonar (one, fixed), CodeRabbit on `b9a179d0` (three,
  fixed in `12b63a05`). `12b63a05` had no full review. Sourcery did not review.
- The owner answered one question: deliverable 4, "State the limit".
- For the runbook (plan-marshall's): two forms the gate rewrites are not named there, a second build of 12 minutes; a
  pull request number reserved for the `*Fixed:*` lines went to a ledger pull request.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-37, PLAN-42 and PLAN-35. No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-41: `shipped`, `pr` = `#259`, `landing` = `landings/PLAN-41.md`; message archived; row and spec archived.

## Follow-Ups

- PLAN-44, deliverable 3: m1, m2, m3.
- PLAN-43, deliverable 4: GDR-STORE-19 and the Javadoc of `PersonDirectory` still say "unlinked" without the bound.
