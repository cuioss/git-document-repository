# Landing analysis: PLAN-66, proofs read once, and refusals tested

epic: libraries-iteration-2
workstream: WS-08
pr: #315

- Pull request: #315, merged through the merge queue as `ec24b0a2` on 2027-01-02 02:00 UTC (50 files, +2769 / −315, one PR).
- Run: `/land-spec`, runbook lane `rb-66-proofs-read-once-and-refusals-tested`, Opus 5.6, effort not named, plugin 0.1.2369. Landing message `rb-66-proofs-read-once-and-refusals-tested-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge (2027-01-02): the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 1 body finding, not read as handled (known reading after a merge; the lane counts 1 handled). The lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The verification reads each note once | shipped-as-specified; 3,000 proofs from 6.4 s to 0.6 s (lane) | `NotesChain`, `GitNotes`, `AnchorVerification`; `NotesChainTest`, `AnchorVerificationCostTest` |
| 2 | No reader misses that `main` was out; `subscribe` inside a step is refused | shipped-as-specified | `RepositoryGuard.timesTakenOut`, `GitPersonDirectory`, `Catalogs`, `StoreClone.subscribe`; `RepositoryGuardTest`, `MainFaultTest`, `NestedWriterCallTest` |
| 3 | The index tells a path it cannot hand over | shipped-as-specified | `StoreIndex`, `DocumentIndex`, `DocumentHistory`; `StoreIndexTest`, `DocumentSearchTest`, `DocumentHistoryTest`, `InboxQueryTest` |
| 4 | Tests for the refusals (STORE-D-3, TEST-2) | shipped but for the rows on `TransitionStep` (PLAN-64 took them) and m3 | `SshSignaturesTest`, `AllowedSignersTest`, `AnchorNotesTest`, `Rfc3161VerifyTest`, `AnchorVerificationTest` and others |
| 5 | Documents | shipped-as-specified but for m1 and m2 | requirements, designs, guides, two `*Fixed*` lines |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (level-3) on the merge commit, for this landing alone: the new reader decides which proofs count. The orchestrator re-read m1 and m2 at `7dded25e`. Nothing was run.
- **Verdict:** layer 1 clean; layer 2 findings (minors); layer 3 clean. **No blocker, no major.** The leaf rated m1 major; the orchestrator rates it minor.

### Layer 3 — Correct

- Read without a defect: added, changed, removed and returned notes, a rearranged fan-out, malformed trees, the limit, and no proof passes that failed before. A merge in the notes history is followed by its first parent only, as before.
- Main code outside the declared surface (`NotesChain` and `GitNotes` in `git-core`, `DocumentHistory` in the inbox) is explained by the run: one reader knows the form of a notes tree. No other plan changed these files.

## Minors

- m1 `StoreWriter.java:1288-1293` and `git-store/doc/usage.adoc:801-806`: the recipe for `timesTakenOut` does not say that a state read while the branch is out counts as not current. A component that keeps it meets the same count after the return and can answer "nothing there" until its listener is called. `takenOut()` forbids to take such a branch for absent, and the readers of the library publish the state as stale; the window is narrow.
- m2 `git-store/doc/design.adoc:2576-2585` compares the cost with the former full read, which no longer exists; documents state the current state only.
- m3 The guard on the length of an SSH signature has no test that fails without it; the JDK refuses such a signature as well (lane).
- m4 `Deadlines`: a version above 16 MiB in the history makes the document search `UNAVAILABLE`, while one that cannot be decoded is passed over (lane, documented).
- m5 A reader that loads while an open takes `main` out and then withdraws that keeps its stale mark until the next commit of `main` (lane).
- m6 `main` deleted on the remote while the clone lacks it leaves the directory `UNAVAILABLE` until the next commit (lane, documented).

## Metrics and Anomalies

- `total_tokens`: unknown. No reviewer saw `4582276b` (the merge of `main`) and `df8d379b` (the fixes of the review); CodeRabbit confirmed the fix of `NotesChain` in its thread.
- Builds of mutations held the worktree up to 29 minutes.

## Routing and Merge Behavior

- One pull request through the merge queue, after `main` with #314 was taken in. CodeRabbit: 5 threads and 1 body finding, all handled. Sourcery refused the size (optional). `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-66: `shipped`, `pr` = `#315`, `landing` = `landings/PLAN-66.md`; message archived; row and spec archived.

## Follow-Ups

- m1 and m2 are sentences; they go with the plan for the majors of PLAN-64 and PLAN-65. An earlier repository of an alias anchored in a later one still waits for an ADR.
