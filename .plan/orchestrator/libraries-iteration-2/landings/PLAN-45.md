# Landing analysis: PLAN-45, a transfer ends at a deadline, and a clone of another account is refused

epic: libraries-iteration-2
workstream: WS-08
pr: #272

- Pull request: #272, merged through the merge queue as `9e72367a` on 2026-12-27 12:20 UTC (head `4d143ef7`, 17 files, +2352 / −95, one PR).
- Run: `/land-spec`, runbook lane `rb-45-transfer-deadline-and-clone-owner`, Fable 5.2, effort not named, plugin 0.1.2338. Landing message
  `rb-45-transfer-deadline-and-clone-owner-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard
  pass. `review-gate` reads 2 body findings as not handled, the known reading after a merge; the message says both were. The lane's Sonar
  `0` and its coverage of new code (81.9 %) are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | One deadline for a whole transfer (SEC-A-1, part of `git-core`) | shipped-as-specified; 10 minutes, 60 for the fetch of a clone, by the owner's answer | `TransferDeadline`, `GIT_CORE-107`; `TransferDeadlineEndToEndTest`, `TransferDeadlineTest` |
| 2 | A directory of another account is refused (SEC-A-2) | shipped-as-specified; exception `ForeignDirectories.ALLOWED`, by the owner's answer | `OwnDirectory`; `ForeignDirectoryTest` |
| 3 | Documents | shipped, with m1 and m2 below | GDR-CORE-3, 7, 8 with design, usage, extending guide, log messages, `AGENTS.md`, two `*Fixed:*` lines |

Beyond the spec: the deadline ends a blocked write and a slow reply head; `initCache` checks an empty directory and creates a missing one for
its owner alone.

## Three-Layer Analysis

Read by the orchestrator: every changed source, test and document and the reviews, by reading only. Verdict: **no blocker, no major.**

### Layer 1 — Specified

- H1 is half true: a wrapped connection factory does not reach a blocked write or a slow reply head; the run closes the socket from another
  thread. H2 and H3 are confirmed.

### Layer 2 — Implemented

- Every Done-when is met by a test that can fail.

### Layer 3 — Correct

- A clone and a fetched commit are whole or absent; `git-store` is not affected by m1, since its remote must speak the smart protocol.

## Minors

- m1 A `fetch` over the "dumb" HTTP protocol that the deadline ends can leave a branch on incomplete objects. JGit 8.0.0 falls back to
  `WalkFetchConnection` for a server that is not smart (`TransportHttp.getConnection`), leaves its loop on a cancellation without an
  exception (`WalkFetchConnection.doFetch:204`) and writes the references. The next fetch skips a reference that has not moved, so nothing
  repairs it. `git-core/doc/design.adoc:922` and the Javadoc of `RepositoryOperations.fetch` say less. Read in the source of JGit, not run. PLAN-50.
- m2 The Javadoc of `TRANSFER_DEADLINE_SECONDS` promises an end one read timeout after the deadline at most, which does not hold with
  another HTTP connection factory. PLAN-50, text.
- m3 Unverified: the `CONNECT` exchange with an HTTPS proxy runs before the TLS socket exists, so its socket may be unknown to the deadline.
  PLAN-50, hypothesis.
- Record only: each transfer opens its connections anew; the race of two clones and "JGit returned after a cancellation" of `fetchCommit`
  have no test (disclosed); an account without a name must use `ALLOWED`; the wait for the transport lock in `RepositoryGuard` has no limit.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Two questions asked.
- Commits `4e955e9c`, `15a3ac8d`, `61b00c40` and `4d143ef7` had no formal review. Sourcery reviewed nothing: its allowance is used up.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-46 and PLAN-47. The pull request number changed twice while it ran. No collision.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-45: `shipped`, `pr` = `#272`, `landing` = `landings/PLAN-45.md`; message archived; row and spec archived.

## Follow-Ups

- PLAN-50: m1, m2, m3. No plan: the limit of the wait for the transport lock.
