# Landing analysis: PLAN-43, the closing record and the retention listing tell the whole truth

epic: libraries-iteration-2
workstream: WS-08
pr: #268

- Pull request: #268, merged through the merge queue as `aab95b36` on 2026-12-27 01:35 UTC (parent `1910dc2e`, head `207e3644`, 28 files,
  +1146 / −270, one PR).
- Run: `/land-spec`, runbook lane `rb-43-rollover-closing-and-listing`, Opus 5.6, effort not named, plugin 0.1.2338 (lane 0.1.2345, at the
  end 0.1.2346). Landing message `rb-43-rollover-closing-and-listing-001` (landing-check: complete except `total_tokens`, sent as
  `unknown`).
- Re-read after the merge: 0 unresolved threads; on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`,
  `conclusion` and Scorecard pass. `review-gate` counts 3 review-body findings and reads 0 as handled after the merge, so the lane's
  `3 of 3` is not re-verified, nor is its Sonar `0`.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`F/` = `git-forms/src/main/java/de/cuioss/git/document/forms/`, `S/` = `git-store/src/main/java/de/cuioss/git/document/store/`; at
`aab95b36`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A repository is not closed at a counter behind its alias (PLAN-37 M1) | shipped, and more: refused too while an entry has the next number | `F/RunningNumbers.java:252-255`, `:535-551`; `AliasRolloverTest` `closingWithoutAKnownCounter`, `closingWithAKindOfAnotherPath` |
| 2 | A listing that leaves a document out says so (PLAN-37 M2) | shipped-as-specified; the collection is named, by the owner's answer | `S/UnreadCollections.java`, `S/AliasDocuments.java:138`, `:318-341`; `AliasDocumentsTest`, `AliasRolloverTest` |
| 3 | Three small points | shipped-as-specified; (b) is a test that passed before as well | `F/TransitionSave.java:164-174`; `AliasRolloverTest` `clonePredatesTheFirstEntry` |
| 4 | Documents, with what PLAN-41, PLAN-42 and PLAN-44 left | shipped, with the minors below | requirements, designs, guides, Javadoc, `AGENTS.md`, three files of the report |

Every touched file is explained; none lies in the excluded modules.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only; no write reported. Verdict: **layer 1 sound;
layer 2 implemented; layer 3 no blocker, no major.** The orchestrator re-read the first three minors at their lines.

### Layer 1 — Specified

- The premises held. The owner's question is settled: the listing names the collection only, in `unread`.
- The hypothesis on the cost is answered by the lane's measurement: 0.5 to 0.9 s for 1,000 documents, 5 to 7 s for 3,000, each with a
  working branch. The cost grows with the documents times the branches; the design states it. The operator was not asked whether it is
  acceptable.

### Layer 2 — Implemented

- Every Done-when a reading can settle is met by a test that can fail, but for the day of the rollover, which passed before.

### Layer 3 — Correct

- No path gives a number twice for a repository the library wrote. Every refused repository has a way out (`within` or `continuing`).
- The fetch before a refusal runs at most once per call, before any draft; no new order of locks.
- The listing errs towards `UNAVAILABLE`, `REFUSED` or a name too many.

## Minors

- m1 `close` looks at the next number only (`F/RunningNumbers.java:546-550`): after an import without a counter file and with a gap
  (`R-100` alone) the first repository closes at 0, and a later one reaches `R-100` again. Requirement and design say "next number", the
  usage guide reads as if every such import were caught. PLAN-46, text.
- m2 The Javadoc of `S/AliasDocuments.java:211-213` promises that a repository holding a document is never listed as empty; only branches
  are read, as design and usage say. PLAN-46, text.
- m3 A tree that cannot be read on a branch no index reads ends the listing as `an index of the alias is stale`, names no branch and logs
  nothing (`S/AliasDocuments.java:330`). Needs a damaged clone. Record only.
- m4 GDR-STORE-19 states the link by the subject hash for every provider; the Javadoc limits it to `git`. PLAN-46, text.
- Record only: `RepositoryDocuments` says "a file starting with a dot", the code passes over a directory too; `close` without the registry
  compares the path and not the alias; no test for an `Earlier` that throws in `close`, nor for a path of two segments in the listing.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. One question asked.
- Reviews: own review (1 major, fixed), CodeRabbit on `91833f09` (3 threads, 3 body findings). `986fb8f4`, `d9204a5c`, `7b3387c4` and
  `207e3644` had no full review. Sourcery's quota is used up.
- **`StoreIndex.open` grows with the square of the documents that have a working branch:** 4.4 s for 1,000, 45 to 51 s for 3,000 (measured
  by the lane, not caused by it, in no finding of the report). Under Open Defects.
- The last gate run overlapped with a build of another repository, whose Maven process the kernel killed for memory: the look for other
  builds has to cover other repositories (plan-marshall's).

## Routing and Merge Behavior

- One pull request through the merge queue, after #266, whose merge it took in; beside PLAN-45. No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-43: `shipped`, `pr` = `#268`, `landing` = `landings/PLAN-43.md`; message archived; row and spec archived.
- The two majors of PLAN-37 are closed; their entry left Open Defects.

## Follow-Ups

- PLAN-46: m1, m2, m4. No plan: the cost of `StoreIndex.open`.
