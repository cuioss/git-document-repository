# PLAN-08 landing: the messaging concept

epic: libraries-iteration-2
workstream: WS-04
PR: cuioss/git-document-repository #148 (`bd72886`), merged through the queue; base `dd2bd96`
message: `plan-08-messaging-concept-038.md` (`landing-check`: `complete: false`, `sonar_open_new_issues`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 Concept | shipped-as-specified | `doc/concepts/messaging.adoc`, two diagrams. |
| 2 Decisions and module structure | shipped-modified | ADR-0014 also holds D17 to D24, "rules the design adds", which the owner did not decide. |
| 3 Requirements | shipped-as-specified | GDR-MSG-1 to 8, GDR-INBOX-1 to 8. |
| (fourth, as reported) | done | The plan counted 4 of 4. |

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: depth of a merged read, separate context). No build.
**Verdict: no blocker; the design leaves open or gets wrong several points a build cannot settle on its own.**

Re-read by the orchestrator at `bd72886` (column "re-read").

| id | severity | finding | re-read |
|---|---|---|---|
| M1 | major | Draft refs are per (author, collection, id), so two concurrent sends of one sender to one recipient share one draft: one save delivers both under its attestation, the other gets `draft: not found` (`messaging.adoc:164`, `DraftReferences.java:145-162`). | yes |
| M2 | major | `git-store` cannot discard a failed draft, so the requirement "a failed delivery or mark-done is not carried by a later save" cannot be met with it (`messaging.adoc:111-113`; no git-store requirement records the change). | yes |
| M3 | major | How the SPI hands the sender's attestation to the inbox, and whether external channels get it, is not said (GDR-MSG-8, GDR-INBOX-1). | yes |
| M4 | major | The link is filled from a typed link, a `git-forms` type, while `git-messaging` depends on `git-store` only (ADR-0014:44). | yes |
| M5 | major | No closed list of messaging outcomes; success against `DELIVERED_BY_FALLBACK`, failed, refused and dropped is unnamed. | yes |
| M6 | major | A dropped fallback leaves the requested type's outcome open (the concept lists it as an open question; default case `INTERNAL` plus `EMAIL` without an address). | yes |
| M7 | major | Retention and erase are commits with no actor or attestation, and nothing says what calls retention (GDR-STORE-13). | no |
| M8 | major | GDR-INBOX-8 declares an exception to GDR-GEN-8 ("one signed root commit"), which is not amended; recipient branches do not fit one root commit. | yes |
| M9 | major | The new `git-store` collection kind has no requirement. | no |
| M10 | major | "Deadlines that became due in a window" is undecidable against `Deadlines.due` (state left since, several occurrences, a date set into the past). | no |
| m | minor | A failed save leaves message text in a local draft that neither erase nor retention reaches; GDR-INBOX-6 drops parts of two decisions; GDR-MSG-5 adds a "configuration" mapping; design text in four requirement sentences; under-specified limits and queries; unknown-pseudonym outcome; the technical sender's person entry only in the concept. | no |

| rule | verdict |
|---|---|
| ids from 1 without gaps; xrefs; domain terms; no test verifies a document | conforms |
| requirements hold "must" statements only | deviates (minor) |

## Routing (profile `consolidating`)

M1 to M10 are open design questions of modules not yet built; each goes as an inbound note to the plan that builds it:
M3 to M6 to PLAN-09, M1, M2, M7, M9, M10 to PLAN-10, M8 to PLAN-10 with the later rotation plan. No deliverable
appended: whether these become deliverables is the operator's choice at emit time. Minors stay here.

## Metrics and anomalies

- Tokens `41,006,237`; wall clock `16,504` s (4 h 35 min); `effort=high`; `plugin_version` 0.1.2254.
- "`verify` on Java 21, 25, 27" not met as worded: CI skips the build for documentation only. `verify -Ppre-commit`
  green on Java 25 (3155 tests). Sonar open-finding count `unknown`; the operator selected to merge with it unknown.
- `functional-review` and `code-review` recorded `skipped`; the last two commits were reviewed by nothing (bot quotas).

## Routing and merge behavior

- `review-gate` re-read 2026-12-11: 0 open threads, 0 findings, `merge_allowed: true`. The landing reports 9 of 9
  review-body findings handled; nothing is contradicted.
- `cleanup_owed=false`; worktree and branch removed.

## Reconciliation actions

- [x] row `status` → `shipped`; `pr`, `landing` stamped
- [x] PLAN-09 and PLAN-10 specs: inbound notes
- [x] candidate lessons: 004 to 023 and 032 consolidated into `2026-12-11-15-001`, `-002`, `-003` or noted for PLAN-09
  (021); 001 to 003, 024 to 031 and 033 to 037 concern `plan-marshall`, discarded here
- [x] epic.md, resume anchor, `queue-view.md`

## Follow-Ups

- **Operator:** confirm or change ADR-0014 D17 to D24; the plan-marshall candidates (33 now owed).
