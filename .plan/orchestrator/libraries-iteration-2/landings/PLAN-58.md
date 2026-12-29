# Landing analysis: PLAN-58, a document has a directory for the library, and a save can come from the step alone

epic: libraries-iteration-2
workstream: WS-09
pr: #295

- Pull request: #295, merged through the merge queue as `fc890711` on 2026-12-29 17:47 UTC (head `732444aa`, 29 files, +2147 / −109, one PR).
- Run: `/land-spec`, runbook lane `rb-58-reserved-directory-and-step-save`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-58-reserved-directory-and-step-save-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 1 body finding, not as handled, the known reading after a
  merge. The lane's Sonar `0`, coverage 92.2 % and test count (6,366) are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | ADR-0019 says what a template and a condition see | shipped-as-specified: they go on reading `gdr.state`; the name is `gdr/` (owner, 2026-12-29) | ADR-0019, the table of the steps |
| 2 | A save from the step alone | shipped-as-specified | `StoreWriter.saveFromStep`, `SaveAttempt.runStep`, `SaveFromStepTest` |
| 3 | The directory is the library's | shipped-as-specified | `OwnFiles` at its three points, `DocumentLayout.isReserved`, `isRead` |
| 4 | It is no content | shipped-as-specified; one walk of its own for the version check | `ContentChange`, `TransitionGuards.sameDirectory`, `VersionHistory.since`, `CloneReader.newestContentChange` |
| 5 | Documents | shipped-as-specified | GDR-STORE-3, GDR-FORMS-3, -5, -19, -20, -22, ADR-0008, ADR-0016, guides, duties |

Outside the expected surface, each explained: `SaveRequest.java` (the draft reference may be absent), `CloneReader.java` (the walk; PLAN-56 names it too), `git-store/README.adoc`, `doc/concepts/schema-driven-documents.adoc`.

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources and of the documents, the names and assertions of the new tests, the callers of the changed members. No second reader, and nothing was run. Verdict: **no blocker, no major**.

### Layer 1 — Specified

- Both hypotheses of the spec are confirmed by the run with their lines.

### Layer 2 — Implemented

- Every deliverable traces to code and to a test with a control beside it. The refused, the lost, the empty and the failed save each compare every record of the draft before and after.

### Layer 3 — Correct

- `runStep` touches no reference of a draft on any way out; `publish`, `accepted` and `unchanged` pass over the draft when there is none, and a save with a draft runs the same statements as before.
- `newestContentChange` counts a merge as a change when it differs from any parent, the rule `RepositoryReader.history` had there before, so no finalize reads differently for a merge.

## Minors

- m1 `CloneReader.changedContentOutside` lists the directory of each found commit and of its parents again, twice each. It adds to the repeated reads of `VerifyFourEyes` (m1 of landings/PLAN-49.md).
- m2 The binaries, the moves, the events and the due check of an anchor have no test through `saveFromStep`; they share the code of `save`. The first caller of step 2 needs them.
- Info: a directory with nothing but files below `gdr/` counts as an entry that exists; documented.

## Metrics and Anomalies

- `total_tokens`: unknown. 14 builds waited 14 to 42 minutes each, about five hours, behind other sessions. CodeRabbit found two wrong versions of the walk of deliverable 4; the third is covered by two tests.

## Routing and Merge Behavior

- One pull request through the merge queue. `cleanup_owed=false`; the worktree and the branch are gone. PLAN-56 and PLAN-57 have taken `main` in since.

## Reconciliation Actions

- Row PLAN-58: `shipped`, `pr` = `#295`, `landing` = `landings/PLAN-58.md`; message archived; row and spec archived.

## Follow-Ups

- For step 2 of ADR-0019 (P-B): m2, and the review of a per-document kind. Its reviewed commit is an equality of commit ids, so a status the library writes onto that branch ends the review until step 4 compares a digest.
- m1 goes with SEC-B-4 and SEC-B-8.
