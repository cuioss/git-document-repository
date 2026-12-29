# Landing analysis: PLAN-55, a reference that cannot be read is never taken for one that is not there

epic: libraries-iteration-2
workstream: WS-08
pr: #293

- Pull request: #293, merged through the merge queue as `232b777d` on 2026-12-29 04:53 UTC (head `f6184dd6`, 61 files, +2910 / −257, one PR).
- Run: `/land-spec`, runbook lane `rb-55-checked-reference-listing`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-55-checked-reference-listing-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 2 body findings, none as handled, the known
  reading after a merge. The lane's Sonar `0`, coverage 86.4 %, the 28 failing tests without the fix and the times (37 ms, 79 ms) are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | One checked listing (SEC-B-7, STORE-C-2) | shipped-as-specified | `CheckedReferences`, `RepositoryReader.references` |
| 2 | The expiry destroys no draft behind a damaged file (M1 of PLAN-51) | shipped-as-specified for a loose file; `packed-refs` stays open (m2) | `DraftExpiry` |
| 3 | An unreadable draft and the collection (M2 of PLAN-51) | shipped by the owner's answer: `FAILED` until a person removes the draft | `GIT_STORE-125`, forced `RepositoryReader.delete` |
| 4 | Index, hold, draft search, inbox | shipped-as-specified, with the effect of M1 | `StoreIndex`, `BranchHold`, `DraftReferences`, `OpenMessages` |
| 5 | Checkpoint, versions and the CI checks | shipped except one case of `ListDocuments` (M3) | `Checkpoints`, `VersionTags`, `ListDocuments` |
| 6 | Documents | shipped, with the false sentences of M1 and M2 | GDR-CORE-23, designs, guides |

Outside the expected surface, each explained by the run: Javadoc in `git-directory`, documents of `git-forms` and `git-messaging-inbox`, `StageOperationsTest`.

## Three-Layer Analysis

Read by one leaf (level-3, read-only) on the merge commit; the orchestrator read `CheckedReferences` whole, the hold and the push, and re-read M1 to M3 and m1 to m5 at their places. The way of M1 through the push was found
by the orchestrator. Nothing was run. Verdict: **no blocker, three majors (layer 3)**.

### Layer 1 — Specified

- The spec lets the hold end as `FAILED` and does not say that every save and finalize runs through the hold.

### Layer 2 — Implemented

- Every deliverable traces to code and to a test that can fail. The one call left of JGit's listing is in `CheckedReferences`.

### Layer 3 — Correct

- **M1** one damaged reference file stops every save of every user of the clone. Two ways:
  - any file below `refs/`, the draft of one user too: `JGitRepositoryOperations.push` (`:1129`) answers the commit id it pushes with `GitIdentity.lookup`, which lists every reference (`GitIdentity.java:340-346`). The push ends as `FAILED`, which
    a save takes for one that may be published unseen (`SaveAttempt.publishedUnseen`). `RepositoryReader.snapshot` of a commit id goes the same way, so the index, the configuration of the kinds and `OutputCheck` fail with it;
  - a file below `refs/heads/` or `refs/fetched/heads/`, such as the inbox branch of one person: `BranchHold` (`:470-477`) ends before any branch is held, and an attempt of a save ends at that (`SaveAttempt.java:150-152`).
  Before #293 JGit left such a file out and the others went on. The limits in `git-store/doc/usage.adoc:1307-1321`, `doc/duties.adoc:308-313` and `AGENTS.md` name open, fetch and finalize and never the save. It needs a fault, it fails
  closed and loses nothing: no blocker.
- **M2** `git-store/doc/usage.adoc:698`: "ends the fetch as `FAILED` naming it, after every other branch was moved" is false for a damaged file: no branch moves and the alias is named. `AGENTS.md` ("no branch stops
  another") says the same.
- **M3** `ListDocuments.java:412`: `add` asks `exactRef` and adds nothing for `null`. With a damaged file of `main` and no entry in `packed-refs` the run lists no document of `main` and exits `0`, against the
  `*Fixed:*` line of SEC-B-7.

## Minors

- m1 `DraftReferences.java:309`: a damaged file of a draft reads as no draft, so the next write of that user lays a new draft over it, and the next expiry collects the old commits. `AppliedDrafts.java:283` reads a damaged record as none. The spec left a lookup by
  name out; no document says that it is unchecked.
- m2 `CheckedReferences`: `packed-refs` is outside the check. An emptied one takes its references out of the listing, and the expiry takes those drafts for deleted.
- m3 `CheckedReferences.java:363`: a foreign file such as `.DS_Store` below `refs/` ends every listing.
- m4 `ExpiryReport.java:34`, `GitStoreLogMessages.java:378`: "until an operator removes its reference"; the user's `discardDraft` does it too.
- m5 `DraftExpiry.java:554`: with an unparsable draft every failure of the collection is laid to the draft, whatever its cause.
- m6 STORE-C-6 (low) is closed by the refused subscription and has no `*Fixed:*` line.
- Info: `StoreWriter.subscribe` throws `UncheckedIOException`; documented. `deleteOrphanedApplied` reports `refs/applying/` as `refs/applied/`.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. The first CI run was red for a test that depended on JGit's memory of a file. No full review saw `f6184dd6`.

## Routing and Merge Behavior

- One pull request through the merge queue. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-55: `shipped`, `pr` = `#293`, `landing` = `landings/PLAN-55.md`; message archived; row and spec archived.

## Follow-Ups

- M1 to M3 and m1 to m6: PLAN-56 (staged; operator, 2026-12-29), with NEW-STORE-D-1 and m2 of landings/PLAN-48.md.
