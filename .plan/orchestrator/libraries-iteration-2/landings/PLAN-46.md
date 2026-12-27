# Landing analysis: PLAN-46, a refused match names its field, and the anchor notes have a limit of their own

epic: libraries-iteration-2
workstream: WS-08
pr: #276

- Pull request: #276, merged through the merge queue as `12ca8979` on 2026-12-27 16:32 UTC (parent `342a1c10`, head `037f443c`, 36 files,
  +1366 / −122, one PR).
- Run: `/land-spec`, runbook lane `rb-46-refused-matches-and-anchor-notes`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-46-refused-matches-and-anchor-notes-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard
  pass. `review-gate` reads 3 body findings as not handled, the known reading after a merge; the message says all were. The lane's Sonar `0`
  and its coverage of new code (97.5 %) are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A refused match names its field (PLAN-35 M1) | shipped-as-specified; `DataNode.at` is removed, a value at several places is refused at each | `MatchBudget.apart`, `refuseBelow`; `EvaluatedLocations.satisfies`; `SchemaFields.named`; `RefusedMatchLocationTest` |
| 2 | The anchor notes and their bound (PLAN-35 M2) | shipped-as-specified; an own limit of 1,000,000 notes, by the owner's answer | `GitNotes.notes`, `MAX_NOTES`, `write`; `AnchorEngine.prepare`; `GitNotesLimitTest`, `AnchorNotesLimitTest`, `AnchorEngineTest` |
| 3 | Tests PLAN-35 left out | shipped-as-specified | `CloneReaderTest`, `ListDocumentsTest`, `OversizedTreeTest`, `TreeBoundTest` |
| 4 | Documents | shipped-as-specified | requirements, design and usage of three modules, ADR 0006, two `*Fixed:*` lines, `AGENTS.md`, Javadoc |

Files outside the declared surface are named in the pull request: two fixtures of `git-testing` with their test, the Javadoc of
`TreeTooLargeException`, `git-core/doc/usage.adoc`.

## Three-Layer Analysis

Read by the orchestrator: every changed source and document and the new tests, by reading only. Verdict: **no blocker, no major.**

### Layer 1 — Specified

- Both premises held. The one caller of `DataNode.at` was the defect, so the method went.

### Layer 2 — Implemented

- The three effects of M1 have a test each, one of them through the completion of a stage. The run reports each as failing before the fix.
- 201,000 notes are read, written onto and verified; one note above the limit is refused before the reference moves; a subtree named many
  times ends after a counted number of reads.

### Layer 3 — Correct

- The refusals of a value validated alone are kept with its answer and recorded at every place of it, so the cache hides none.
- The notes are kept in ordered collections: the ids of a fetched notes tree are chosen by its writer and could share one hash.
- A due check at the limit asks for no proof and still drops a kept proof that extends another tip.

## Minors

- None that needs a plan. Disclosed and recorded only: the work of `VerifyAnchors` grows with the square of the number of proofs; every
  write of a note measures the whole notes tree; a repository at its limit stays there, and each checkpoint it still makes has no proof; a
  due check that reaches the limit on its way obtains one proof it cannot publish.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Two questions asked, one of them on the version skew of the executor (13).
- `037f443c`, the fixes of the review, had no formal review; CodeRabbit accepted the three points in its answers. Sourcery reviewed nothing.
- Two builds ended as `timeout` before a thread dump showed the hash maps as the cause.

## Routing and Merge Behavior

- One pull request through the merge queue, after PLAN-45 and PLAN-47. No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-46: `shipped`, `pr` = `#276`, `landing` = `landings/PLAN-46.md`; message archived; row and spec archived.
- The two majors of the merged PLAN-35 are closed.

## Follow-Ups

- An owner's decision when it matters: may a later repository of an alias anchor the subjects of an earlier one whose notes are full.
