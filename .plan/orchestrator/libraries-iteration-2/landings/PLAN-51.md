# Landing analysis: PLAN-51, the draft expiry destroys nothing it cannot see, and a leftover lock file stops nobody

epic: libraries-iteration-2
workstream: WS-08
pr: #286

- Pull request: #286, merged through the merge queue as `9de2bd03` on 2026-12-28 20:54 UTC (head `8d4941e5`, 35 files, +2130 / −207, one PR).
- Run: `/land-spec`, runbook lane `rb-51-draft-expiry-and-leftover-locks`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-51-draft-expiry-and-leftover-locks-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 2 body findings, none as handled, the known
  reading after a merge. The lane's Sonar `0`, test count (1692 in `git-store`) and coverage are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | No collection while the references cannot be listed, no exception from it (SEC-B-6, STORE-B-5) | shipped-as-specified, wider than asked (unreadable files too); gap M1 | `DraftExpiry.java:326-385`, `:560-590` |
| 2 | One unreadable draft stops nobody, the caller learns what was deleted (STORE-B-6, STORE-B-7) | shipped, by the owner's answer (a report record); the collection part does not hold (M2) | `ExpiryReport`, `DraftExpiry.Run` |
| 3 | A slow upload (STORE-B-4) | shipped by the documents, by the owner's answer; a list lacks an entry (m4) | `usage.adoc` § Limits, `RepositoryGuard` |
| 4 | A lock file of a killed process (SEC-A-7) | shipped-as-specified, by the owner's answer (removed at the first opening) | `LeftoverLocks`, `RepositoryGuard.atFirstOpen`, `CloneOpening.java:234-235` |
| 5 | An expected blob id of any text is a result (STORE-B-1) | shipped, wider than asked (nine places) | `GitIdentity.isFullCommitId`; no `ObjectId.isId` left in the main sources of `git-store` |
| 6 | Documents | shipped, with the false sentences of M2, m2 and m3 | GDR-STORE-7, GDR-STORE-26, design, usage |

Outside the expected surface: `doc/duties.adoc`, which came with #285 during the run; named by the run.

## Three-Layer Analysis

Read by one leaf (level-3, read-only) on the merge commit; the orchestrator read `DraftExpiry` and `LeftoverLocks` whole and re-read M1, M2, m1, m2 and m4 at their places, M1 also in the
bytecode of JGit 8.0.0. Nothing was run. Verdict: **no blocker, two majors (layer 3)**; the removal of lock files shows no defect.

### Layer 1 — Specified

- The spec knew the directory JGit cannot list and not the file it cannot use. The run found the unreadable file; the empty and the cut-off one stay open (M1).
- Deliverables 1 and 2 collide: a draft is a root of the collection, so a draft JGit cannot parse is a commit that ends the collection (M2).

### Layer 2 — Implemented

- The order is check, drafts, records, uploads, collection, all under the exclusive side; every delete expects the tip that was read.
- The tests that take rights away are skipped for an account that ignores them. m5: the replaced `isId` places beside the save and the draft have no test.

### Layer 3 — Correct

- **M1** `DraftExpiry.java:359-385`: the check reads the start of every reference file and does not look at it. JGit takes an empty file, one of fewer than 40 bytes and one without an object id
  for no reference (`RefDirectory.scanRef`, `LooseScanner.scanOne`). A crash or a full disk that leaves such a file at a fresh draft passes the check; the collection with the expiry `now` then destroys
  the commit, which could be recovered until then, and a run may answer `OK`. Contradicts "destroys nothing it cannot see" (`StoreWriter.java:790`) and GDR-STORE-7. It needs a fault, and the
  behaviour is older than the plan: no blocker.
- **M2** `DraftExpiry.java:135-139`: "one unreadable draft stops nobody", the collection included. For a draft whose commit JGit cannot parse the collection ends as `FAILED` at every run, until an operator
  removes the draft. False in `StoreWriter.java:794-796`, the design, `usage.adoc:527-528`, GDR-STORE-7 and the `*Fixed:*` line of STORE-B-6. `unreadableDraftStopsNobody` uses a commit the
  collection can read.

## Minors

- m1 `git-store/doc/usage.adoc:570`: "let the user discard the draft" fails for a draft JGit cannot parse (the evidence of STORE-B-6 shows it).
- m2 `DraftExpiry.java:523-537`: with a locked upload and a failed collection the answer names the collection, not the first step left undone, as GDR-STORE-7 and `StoreWriter` say.
- m3 `doc/requirements/git-store.adoc:132`: "every run must log the number"; a refused, a busy and an unlisted run logs none.
- m4 `RepositoryGuard.java:37-39` and the other lists of lock holders: `Binaries.open` takes the shared side (`CloneWrites.java:224`) and is not named.
- m5 no test for the `isFullCommitId` of `AnchorVerification.java:755`, `AnchorNotes`, `AppliedDrafts` and `SignatureVerification`. Record only.
- Infos, record only: `ReferenceUpdater.java:380` logs the name of a locked draft at DEBUG; a record below `refs/applying/` is reported as `refs/applied/`; `ObjectId.isId` stays in `git-core`
  (`JGitRepositoryOperations.java:1143`, `:1250`, `:1399`, `LinkedWorktrees.java:184`) and `git-forms` (`CloneReader.java:405`), the one before a push lease not traced.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear.
- Three pushes to clear `java:S6539` by moving code before the owner was asked; the owner selected the finding (key in the landing message).
- CodeRabbit reviewed `010ef2b5` once; the fixes of its findings (`4a7e5925`, `e2eac017`, `8d4941e5`) were not reviewed as a whole, by its rate limit. Sourcery did not review.
- Builds waited up to 45 minutes in the queue behind other repositories.

## Routing and Merge Behavior

- One pull request through the merge queue, after `main` with #285 was taken in. PLAN-54 took this merge in for `doc/duties.adoc`.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-51: `shipped`, `pr` = `#286`, `landing` = `landings/PLAN-51.md`; message archived; row and spec archived.

## Follow-Ups

- M1, M2 and m1 to m4: PLAN-55 (staged), with SEC-B-7 and STORE-C-2 (operator, 2026-12-28).
