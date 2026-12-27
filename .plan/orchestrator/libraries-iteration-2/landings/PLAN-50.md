# Landing analysis: PLAN-50, a tree with one name twice, the right merge base, and a fetch that leaves no half branch

epic: libraries-iteration-2
workstream: WS-08
pr: #278

- Pull request: #278, merged through the merge queue as `75d29dbb` on 2026-12-27 20:55 UTC (head `6f99023c`, 22 files, +1088 / −67, one PR).
- Run: `/land-spec`, runbook lane `rb-50-malformed-trees-and-merge-base`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-50-malformed-trees-and-merge-base-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard
  pass. `review-gate` reads 2 body findings as not handled, the known reading after a merge; both are answered in the pull request. The
  lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A tree with one name twice ends a write as `FAILED` (CORE-B-1) | shipped-as-specified, and `worktreeAdd` with it | `RepositoryReader.readIndex`; `InCoreWriterTest.UncheckedFailures#parentTreeWithOneNameTwice`, `ReferenceUpdaterTest.CompareAndSwap#treeWithOneNameTwice`, `JGitWorktreeOperationsTest#startCommitWithOneNameTwice` |
| 2 | A merge base is no ancestor of another one (CORE-B-4) | shipped-as-specified | `RepositoryReader.withoutAncestors`; `RepositoryReaderMergeBaseTest#ancestorWithLaterCommitTime`, `#mergesAcrossAnAncestorWithLaterCommitTime` |
| 3 | A fetch the deadline ends leaves no branch on incomplete objects (m1 to m3 of landings/PLAN-45.md) | shipped-as-specified; smart HTTP protocol only, by the owner's answer | `TransferDeadline.BoundConnection.getContentType`; `SmartHttpOnlyEndToEndTest`, `TransferDeadlineEndToEndTest#fetchThroughAStallingProxyEndsAtTheDeadline` |
| 4 | Documents | shipped, with m1 below | GDR-CORE-4, 7 and 17 with design and usage, `git-testing/doc`, `AGENTS.md`, two `*Fixed:*` lines |

Outside the expected surface: `git-testing/doc` (the two new fixtures), named by the run.

## Three-Layer Analysis

Read by the orchestrator: every changed source, test and document and the reviews, with the JGit 8.0.0 and JDK 25.0.3 sources the change
relies on; nothing was run. Verdict: **no blocker, no major.**

### Layer 1 — Specified

- Both hypotheses are settled: the walking fetch by reading, `RevWalk.isMergedInto` by reading and by an assertion of the test.
- The bypass the run found in its own first version (a redirect to a path that names the service of a push) is closed and tested.

### Layer 2 — Implemented

- Every Done-when is met by a test that can fail. The tests of the smart-only rule assert that the server was asked for `info/refs` alone.

### Layer 3 — Correct

- The guarantee "no reference on objects the repository lacks" also holds for a smart or local transfer the deadline cancels during the
  negotiation, for another reason than the design gives (m1).

## Minors

- m1 The design (`git-core/doc/design.adoc`, _The Deadline of a Transfer_) says that no reference is written because "the transfer of a pack
  either stores the whole pack or throws". A cancellation during the negotiation does neither: JGit 8.0.0
  `BasePackFetchConnection.doFetch:456-458` returns without an exception, and `FetchProcess.fetchObjects:325-328` checks the objects only
  with an object checker, which `fetch.fsckObjects` turns on. What protects the branch then is the reference update, which refuses a missing
  new tip (`BatchRefUpdate.execute:468-471`, `RefUpdate.updateImpl:736-740`, `ReceiveCommand.updateType:720-722`). The statement is right, its
  reason incomplete. Text, no plan; for the next plan that touches this section.
- m2 The deadline through an HTTP proxy can end a transfer with a `NullPointerException` of the JDK instead of `UNREACHABLE`, which ends a fetch
  schedule. Disclosed by the run in the Javadoc, the design and the usage guide. `HttpURLConnection.disconnect` (JDK 25.0.3) reads its client
  several times without a lock, so the exception can in principle also end the thread of the deadline, which then closes nothing again.
  **Decided by the operator on 2026-12-27: it stays documented, no code change.**
- m3 A server that answers `info/refs` with a page of its own and status 200, as a proxy in maintenance does, is now `REFUSED_BY_POLICY` with
  the detail that it does not speak the smart protocol. An application that treats this outcome as permanent would stop at a fault that
  passes. The schedule of `git-store` goes on after it. Record only.
- Record only: a tree that holds a name twice in a form the index can hold is written with the name once (stated in the documents); the
  comparison of several merge bases reads the history below them; a SOCKS proxy is bounded by the connect timeout alone.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. One question asked (smart only).
- Commits `5f61cf44` and `6f99023c` had no formal review. Sourcery reviewed nothing: its allowance is used up until 2027-01-01.
- One quality gate build was reported as `killed` although Maven had finished green; the run read the Maven log and ran the gate again.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-48 and PLAN-49, the first of the three. No collision.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-50: `shipped`, `pr` = `#278`, `landing` = `landings/PLAN-50.md`; message archived; row and spec archived.

## Follow-Ups

- None with a plan. m1 waits for the next change of that section.
