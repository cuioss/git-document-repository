# Landing analysis: PLAN-60, a branch with a fault is told by every reader, and an index follows its clone

epic: libraries-iteration-2
workstream: WS-08
pr: #308

- Pull request: #308, merged through the merge queue as `adf5c0f9` on 2026-12-30 22:34 UTC (49 files, +4397 / −197, one PR).
- Run: `/land-spec`, runbook lane `rb-60-faults-are-visible`, Fable 5.2, effort not named, plugin 0.1.2369 (0.1.2367 at the start). Landing message `rb-60-faults-are-visible-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 1 body finding, not read as handled (known reading after a merge; the lane counts 1 handled). The lane's Sonar `0` and new coverage of 87.4 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A branch taken out by an open is told | shipped by the owner's answers: the whole index is stale; a fault found by a fetch leaves the last checked tip | `RepositoryGuard.takenOut`, `StoreWriter.takenOut`, `StoreIndex.readsTakenOut`; `TakenOutBranchTest`, `MainFaultTest`, `InboxBranchFaultTest` |
| 2 | A call ends only at the fault of a branch it uses | shipped-as-specified | `StoreWriter.fetchFor(Predicate)`, eight callers; `TransitionBranchFaultTest` |
| 3 | A nested call is refused | shipped, wider: an open of the same clone too | `RepositoryGuard.insideCallback`; `NestedWriterCallTest` |
| 4 | Every writer learns of every move, a failed read loses none | shipped-as-specified | `StoreEvents.handOver`, `ListenerDispatch.requeue`, `CommitListener.missed`, `GIT_STORE-127`; `SeveralWritersTest`, `CommitListenerTest` |
| 5 | Opening an index reads each document once | shipped within a limit (m1) | `DocumentPaths.Within`, `StoreIndex.takeDocument`; `StoreIndexOpenCostTest` |
| 6 | Documents | shipped-as-specified | GDR-STORE-9, -10, -22, -26; five designs, the guides, `*Fixed:*` lines |

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources, the added lines of the documents (the end of a long file cut) and a sample of the tests. No second reader, and nothing was run. Verdict: **no blocker, no major**.

### Layer 1 — Specified

- A hypothesis of the run is refuted: one index lock per writer closes a cycle through the observers of two writers. The lock is one per clone.

### Layer 2 — Implemented

- The names of the branches that are out live in the guard of the clone, so each writer tells the same. They are told before the branch goes and are withdrawn when it stays.
- A branch that returns is emitted as returned, so a listener is called also at the tip it read before. A move that cannot be read holds back no other line.

### Layer 3 — Correct

- The two majors of PLAN-56, STORE-C-1, STORE-C-3 and STORE-C-4 are closed. Files listed by an open with 3,000 documents: 9,003,000 before, 6,000 after; time 18.1 s before, about 4.4 s after (measured by the run).

## Minors

- m1 Every working branch has a tree of the collection directory of its own, and the walk passes over its entries: that part still grows with documents times working branches. Stated in the design.
- m2 A reader of the directory or the catalogs that is stopped for a whole cycle of taking `main` out, repair and fetch marks nothing and may answer once from the state before. Closing it needs a count in `StoreWriter`.
- m3 `subscribe` inside a `SaveStep` is not refused and can call the listener under the transport lock, against the lock order the design states.
- m4 A branch whose first fetch failed is told only in the process that saw it; after a restart the first fetch tells it again. Stated in the design.
- m5 Seven interleavings have no deterministic test (named in the message).

## Metrics and Anomalies

- `total_tokens`: unknown. CodeRabbit made three full reviews (18 threads, 1 body finding), all handled. Two commits (`1f1292a9`, `ae5f87a0`) had no full review, only the threads they answer. Sourcery refused the size (optional).
- A fresh agent of the run found one major defect in the fixes of the review; it was fixed before the merge.

## Routing and Merge Behavior

- One pull request through the merge queue, after `main` was taken in (#302, #305, #307). `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-60: `shipped`, `pr` = `#308`, `landing` = `landings/PLAN-60.md`; message archived; row and spec archived.

## Follow-Ups

- m2 and m3 go with the next `git-store` plan, together with m1 and m2 of landings/PLAN-59.md.
